package com.example.memorybridge

import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Logging wrapper keeps local JVM tests independent from Android's unmocked Log implementation. */
object MemoryKakiAiLog {
    private const val TAG = "MemoryKakiAI"
    fun info(message: String) = runCatching { Log.i(TAG, message) }
    fun warn(message: String, error: Throwable? = null) = runCatching { Log.w(TAG, message, error) }
    fun error(message: String, error: Throwable? = null) = runCatching { Log.e(TAG, message, error) }
}

interface InferenceClient {
    val isConfigured: Boolean
    suspend fun generate(request: InferenceRequest): StructuredReply
}

class InferenceException(
    val code: String,
    val userMessage: String,
    val retryable: Boolean,
    cause: Throwable? = null
) : Exception(userMessage, cause)

data class TransportResponse(val statusCode: Int, val body: String)

interface HttpTransport {
    suspend fun postJson(
        url: String,
        body: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        headers: Map<String, String> = emptyMap()
    ): TransportResponse
}

class UrlConnectionTransport : HttpTransport {
    override suspend fun postJson(
        url: String,
        body: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        headers: Map<String, String>
    ): TransportResponse = withContext(Dispatchers.IO) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("X-MemoryBridge-Client", "android-mvp")
            headers.forEach { (name, value) -> setRequestProperty(name, value) }
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            TransportResponse(status, stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty())
        } finally {
            connection.disconnect()
        }
    }
}

class ProxyInferenceClient(
    private val proxyBaseUrl: String,
    private val transport: HttpTransport = UrlConnectionTransport(),
    private val connectTimeoutMs: Int = 8_000,
    private val readTimeoutMs: Int = 35_000
) : InferenceClient {
    override val isConfigured: Boolean = proxyBaseUrl.trim().isNotEmpty()

    override suspend fun generate(request: InferenceRequest): StructuredReply {
        if (!isConfigured) {
            throw InferenceException("not_configured", "Online AI is not configured.", false)
        }
        val payload = JSONObject().apply {
            put("message", request.message)
            put("language", request.language)
            put("context", JSONObject().apply {
                put("summary", request.context.promptText)
                put("hasPersonalData", request.context.hasPersonalData)
            })
            put("history", JSONArray().apply {
                request.history.forEach { message ->
                    put(JSONObject().apply {
                        put("role", message.role)
                        put("content", message.content)
                    })
                }
            })
        }.toString()
        val targetUrl = proxyBaseUrl.trimEnd('/') + "/v1/chat"
        val startedAt = System.currentTimeMillis()
        MemoryKakiAiLog.info("Online request started provider=proxy model=server-configured endpoint=${safeEndpoint(targetUrl)}")

        val response = try {
            transport.postJson(
                targetUrl,
                payload,
                connectTimeoutMs,
                readTimeoutMs
            )
        } catch (e: SocketTimeoutException) {
            MemoryKakiAiLog.error("Online request timeout durationMs=${System.currentTimeMillis() - startedAt}", e)
            throw InferenceException("timeout", "The online AI took too long to respond.", true, e)
        } catch (e: IOException) {
            MemoryKakiAiLog.error("Online request network failure durationMs=${System.currentTimeMillis() - startedAt} type=${e.javaClass.simpleName}", e)
            throw InferenceException("network", "The online AI is unavailable right now.", true, e)
        }

        MemoryKakiAiLog.info("Online response status=${response.statusCode} durationMs=${System.currentTimeMillis() - startedAt}")

        if (response.statusCode !in 200..299) {
            MemoryKakiAiLog.warn("Online HTTP failure status=${response.statusCode} error=${sanitizedError(response.body)}")
            val message = when (response.statusCode) {
                429 -> "The online AI is busy. Please try again shortly."
                in 500..599 -> "The online AI service is temporarily unavailable."
                else -> "The online AI request could not be completed."
            }
            throw InferenceException("http_${response.statusCode}", message, response.statusCode == 429 || response.statusCode >= 500)
        }

        return try {
            StructuredReplyParser.parse(response.body).copy(source = ReplySource.ONLINE).also {
                MemoryKakiAiLog.info("Online response parsed intent=${it.intent.name}")
            }
        } catch (e: Exception) {
            MemoryKakiAiLog.error("Online response parse failure status=${response.statusCode} error=${e.javaClass.simpleName}", e)
            throw InferenceException("invalid_response", "The online AI returned an invalid response.", false, e)
        }
    }

    private fun safeEndpoint(value: String): String = try {
        URL(value).let { "${it.protocol}://${it.host}${it.path}" }
    } catch (_: Exception) { "invalid-url" }

    private fun sanitizedError(raw: String): String = try {
        val error = JSONObject(raw).optJSONObject("error")
        error?.optString("code")?.take(80)?.ifBlank { "unspecified" } ?: "non_json_error"
    } catch (_: Exception) { "non_json_error" }
}

object StructuredReplyParser {
    private const val MAX_REPLY_CHARACTERS = 1_200
    private const val MAX_PARAMETERS = 10
    private const val MAX_PARAMETER_CHARACTERS = 200

    fun parse(raw: String): StructuredReply {
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val root = JSONObject(cleaned)
        val reply = root.optString("reply").trim().take(MAX_REPLY_CHARACTERS)
        require(reply.isNotEmpty()) { "Missing reply" }

        val requestedIntent = root.optString("intent", CompanionIntent.CHAT.name)
        val intent = CompanionIntent.fromWire(requestedIntent)
        val recognizedIntent = CompanionIntent.entries.any { it.name == requestedIntent.trim().uppercase() }
        val parameters = linkedMapOf<String, String>()
        root.optJSONObject("parameters")?.let { objectValue ->
            val keys = objectValue.keys()
            while (keys.hasNext() && parameters.size < MAX_PARAMETERS) {
                val key = keys.next().take(MAX_PARAMETER_CHARACTERS)
                val value = objectValue.opt(key)
                if (value is String || value is Number || value is Boolean) {
                    parameters[key] = value.toString().take(MAX_PARAMETER_CHARACTERS)
                }
            }
        }

        return StructuredReply(
            reply = reply,
            intent = intent,
            parameters = parameters,
            requiresConfirmation = recognizedIntent && intent != CompanionIntent.CHAT && root.optBoolean("requiresConfirmation", false),
            source = ReplySource.ONLINE
        )
    }
}
