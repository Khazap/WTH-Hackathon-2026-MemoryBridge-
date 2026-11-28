package com.example.memorybridge

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StructuredReplyParserTest {
    @Test
    fun parsesKnownIntentAndParameters() {
        val response = StructuredReplyParser.parse(
            """{"reply":"Would you like a game?","intent":"OPEN_GAMES","parameters":{"difficulty":"easy"},"requiresConfirmation":true}"""
        )
        assertEquals(CompanionIntent.OPEN_GAMES, response.intent)
        assertEquals("easy", response.parameters["difficulty"])
        assertTrue(response.requiresConfirmation)
    }

    @Test
    fun unknownIntentFallsBackToChatWithoutConfirmation() {
        val response = StructuredReplyParser.parse(
            """{"reply":"We can talk here.","intent":"DELETE_DATABASE","parameters":{},"requiresConfirmation":true}"""
        )
        assertEquals(CompanionIntent.CHAT, response.intent)
        assertFalse(response.requiresConfirmation)
    }

    @Test(expected = IllegalArgumentException::class)
    fun missingReplyIsRejected() {
        StructuredReplyParser.parse("""{"intent":"CHAT"}""")
    }

    @Test
    fun rateLimitBecomesUnderstandableInferenceError() = runBlocking {
        val client = ProxyInferenceClient(
            "http://proxy.test",
            transport = FakeTransport(TransportResponse(429, "{}"))
        )
        val error = try {
            client.generate(request())
            null
        } catch (caught: InferenceException) {
            caught
        }
        assertEquals("http_429", error?.code)
        assertTrue(error?.userMessage?.contains("busy") == true)
    }

    private fun request() = InferenceRequest(
        message = "Hello",
        language = "English",
        history = emptyList(),
        context = RetrievedContext(emptyList(), "No personal context.", false)
    )

    private class FakeTransport(private val response: TransportResponse) : HttpTransport {
        override suspend fun postJson(
            url: String,
            body: String,
            connectTimeoutMs: Int,
            readTimeoutMs: Int,
            headers: Map<String, String>
        ): TransportResponse = response.also { lastHeaders = headers; lastBody = body }

        var lastHeaders: Map<String, String> = emptyMap()
        var lastBody: String = ""
    }
}
