package com.example.memorybridge

import java.io.IOException
import java.net.SocketTimeoutException
import org.json.JSONArray
import org.json.JSONObject

/**
 * Calls an OpenAI-compatible chat endpoint (Tuas AI) straight from the phone, so the demo
 * APK works without a laptop proxy. The key is baked in at build time from local.properties
 * (TUAS_API_KEY), which is gitignored. Mirrors what backend/server.mjs did.
 */
class DirectInferenceClient(
    private val endpoint: String,
    private val apiKey: String,
    private val model: String,
    private val transport: HttpTransport = UrlConnectionTransport(),
    private val connectTimeoutMs: Int = 8_000,
    private val readTimeoutMs: Int = 35_000,
    private val maxTokens: Int = 350,
    private val temperature: Double = 0.4
) : InferenceClient {
    override val isConfigured: Boolean =
        endpoint.isNotBlank() && apiKey.isNotBlank() && model.isNotBlank()

    fun buildBody(request: InferenceRequest): String = JSONObject().apply {
        put("model", model)
        put("max_tokens", maxTokens)
        put("temperature", temperature)
        put("messages", JSONArray().apply {
            put(message("system", CompanionPrompt.SYSTEM_PROMPT))
            put(message("system", "Selected language: ${request.language}\n${request.context.promptText}"))
            request.history.takeLast(10).forEach { item ->
                val role = if (item.role == "assistant") "assistant" else "user"
                if (item.content.isNotBlank()) put(message(role, item.content.take(2_000)))
            }
            put(message("user", request.message.take(2_000)))
        })
    }.toString()

    override suspend fun generate(request: InferenceRequest): StructuredReply {
        if (!isConfigured) throw InferenceException("not_configured", "Online AI is not configured.", false)
        val startedAt = System.currentTimeMillis()
        MemoryKakiAiLog.info("Direct request started model=$model")

        val response = try {
            transport.postJson(
                endpoint,
                buildBody(request),
                connectTimeoutMs,
                readTimeoutMs,
                // Explicit User-Agent: Tuas sits behind Cloudflare, which rejects some generic agents (error 1010).
                mapOf("Authorization" to "Bearer $apiKey", "User-Agent" to "MemoryKaki/1.0 (Android)")
            )
        } catch (e: SocketTimeoutException) {
            throw InferenceException("timeout", "The online AI took too long to respond.", true, e)
        } catch (e: IOException) {
            throw InferenceException("network", "The online AI is unavailable right now.", true, e)
        }
        MemoryKakiAiLog.info("Direct response status=${response.statusCode} durationMs=${System.currentTimeMillis() - startedAt}")

        if (response.statusCode !in 200..299) {
            val message = when (response.statusCode) {
                429 -> "The online AI is busy. Please try again shortly."
                in 500..599 -> "The online AI service is temporarily unavailable."
                else -> "The online AI request could not be completed."
            }
            throw InferenceException("http_${response.statusCode}", message, response.statusCode == 429 || response.statusCode >= 500)
        }

        return try {
            parseProviderReply(response.body).also {
                MemoryKakiAiLog.info("Direct reply intent=${it.intent} confirm=${it.requiresConfirmation} params=${it.parameters.keys}")
            }
        } catch (e: Exception) {
            MemoryKakiAiLog.error("Direct response parse failure ${e.javaClass.simpleName}", e)
            throw InferenceException("invalid_response", "The online AI returned an invalid response.", false, e)
        }
    }

    companion object {
        /** Pulls the model's text out of an OpenAI-style response and turns it into a reply. */
        fun parseProviderReply(raw: String): StructuredReply {
            val content = extractContent(JSONObject(raw)).trim()
            require(content.isNotEmpty()) { "Provider returned no text" }
            return try {
                StructuredReplyParser.parse(content)
            } catch (_: Exception) {
                // The model answered in plain text instead of JSON: treat it as ordinary chat.
                StructuredReply(content.take(1_200), source = ReplySource.ONLINE)
            }.copy(source = ReplySource.ONLINE)
        }

        private fun extractContent(payload: JSONObject): String {
            val message = payload.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
                ?: return payload.optString("output_text")
            val content = message.opt("content")
            return when (content) {
                is String -> content
                is JSONArray -> (0 until content.length()).joinToString("") {
                    content.optJSONObject(it)?.optString("text").orEmpty()
                }
                else -> ""
            }
        }

        private fun message(role: String, content: String) =
            JSONObject().put("role", role).put("content", content)
    }
}
