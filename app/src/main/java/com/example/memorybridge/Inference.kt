package com.example.memorybridge

import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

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
    suspend fun postJson(url: String, body: String, connectTimeoutMs: Int, readTimeoutMs: Int): TransportResponse
}

class UrlConnectionTransport : HttpTransport {
    override suspend fun postJson(
        url: String,
        body: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int
    ): TransportResponse = withContext(Dispatchers.IO) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("X-MemoryBridge-Client", "android-mvp")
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

        val response = try {
            transport.postJson(
                proxyBaseUrl.trimEnd('/') + "/v1/chat",
                payload,
                connectTimeoutMs,
                readTimeoutMs
            )
        } catch (e: SocketTimeoutException) {
            throw InferenceException("timeout", "The online AI took too long to respond.", true, e)
        } catch (e: IOException) {
            throw InferenceException("network", "The online AI is unavailable right now.", true, e)
        }

        if (response.statusCode !in 200..299) {
            val message = when (response.statusCode) {
                429 -> "The online AI is busy. Please try again shortly."
                in 500..599 -> "The online AI service is temporarily unavailable."
                else -> "The online AI request could not be completed."
            }
            throw InferenceException("http_${response.statusCode}", message, response.statusCode == 429 || response.statusCode >= 500)
        }

        return try {
            StructuredReplyParser.parse(response.body).copy(source = ReplySource.ONLINE)
        } catch (e: Exception) {
            throw InferenceException("invalid_response", "The online AI returned an invalid response.", false, e)
        }
    }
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
