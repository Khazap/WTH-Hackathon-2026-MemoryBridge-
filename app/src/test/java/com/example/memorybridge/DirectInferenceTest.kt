package com.example.memorybridge

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectInferenceTest {
    private fun request(message: String = "Hello") = InferenceRequest(
        message = message,
        language = "English",
        history = listOf(HistoryMessage("assistant", "Hi Mr Tan")),
        context = RetrievedContext(emptyList(), "No personal context.", false)
    )

    private fun providerBody(content: String) =
        JSONObject().put("choices", org.json.JSONArray().put(
            JSONObject().put("message", JSONObject().put("role", "assistant").put("content", content))
        )).toString()

    private class RecordingTransport(private val response: TransportResponse) : HttpTransport {
        var headers: Map<String, String> = emptyMap()
        var body: String = ""
        var url: String = ""
        override suspend fun postJson(
            url: String, body: String, connectTimeoutMs: Int, readTimeoutMs: Int, headers: Map<String, String>
        ): TransportResponse {
            this.url = url; this.body = body; this.headers = headers
            return response
        }
    }

    @Test
    fun sendsBearerKeyModelAndSystemPrompt() = runBlocking {
        val transport = RecordingTransport(TransportResponse(200, providerBody("""{"reply":"Hello!","intent":"CHAT"}""")))
        val client = DirectInferenceClient("https://ai.test/v1/chat/completions", "k123", "test-model", transport)
        val reply = client.generate(request())
        assertEquals("Hello!", reply.reply)
        assertEquals(ReplySource.ONLINE, reply.source)
        assertEquals("Bearer k123", transport.headers["Authorization"])
        val sent = JSONObject(transport.body)
        assertEquals("test-model", sent.getString("model"))
        val messages = sent.getJSONArray("messages")
        assertEquals("system", messages.getJSONObject(0).getString("role"))
        assertTrue(messages.getJSONObject(0).getString("content").contains("Allowed intents: CHAT, OPEN_GAMES"))
        assertEquals("assistant", messages.getJSONObject(2).getString("role"))
        assertEquals("Hello", messages.getJSONObject(messages.length() - 1).getString("content"))
    }

    @Test
    fun parsesIntentFromFencedJson() {
        val reply = DirectInferenceClient.parseProviderReply(
            providerBody("```json\n{\"reply\":\"Shall we play?\",\"intent\":\"OPEN_GAMES\",\"requiresConfirmation\":true}\n```")
        )
        assertEquals(CompanionIntent.OPEN_GAMES, reply.intent)
        assertTrue(reply.requiresConfirmation)
    }

    @Test
    fun plainTextBecomesChat() {
        val reply = DirectInferenceClient.parseProviderReply(providerBody("Good morning, Mr Tan."))
        assertEquals(CompanionIntent.CHAT, reply.intent)
        assertEquals("Good morning, Mr Tan.", reply.reply)
    }

    @Test
    fun missingKeyIsNotConfigured() {
        assertFalse(DirectInferenceClient("https://ai.test", "", "m").isConfigured)
    }

    @Test
    fun httpErrorBecomesInferenceException() = runBlocking {
        val client = DirectInferenceClient("https://ai.test", "k", "m", RecordingTransport(TransportResponse(401, "{}")))
        val error = try { client.generate(request()); null } catch (e: InferenceException) { e }
        assertEquals("http_401", error?.code)
    }

    @Test
    fun unavailableMessagesFollowLanguage() {
        assertTrue(AssistantMessages.get(AssistantMessages.CANNOT_CONNECT, "English").startsWith("Sorry"))
        assertTrue(AssistantMessages.get(AssistantMessages.CANNOT_CONNECT, "中文").startsWith("对不起"))
    }
}
