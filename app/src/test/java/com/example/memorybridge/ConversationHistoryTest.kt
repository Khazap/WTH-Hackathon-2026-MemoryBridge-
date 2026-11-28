package com.example.memorybridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationHistoryTest {
    @Test
    fun historyKeepsNewestMessagesWithinBothLimits() {
        val messages = listOf(
            ChatMessage(ChatRole.USER, "one"),
            ChatMessage(ChatRole.ASSISTANT, "two"),
            ChatMessage(ChatRole.USER, "three"),
            ChatMessage(ChatRole.ASSISTANT, "four")
        )
        val bounded = ConversationHistory.bounded(
            messages,
            ConversationLimits(maxHistoryMessages = 2, maxHistoryCharacters = 20)
        )
        assertEquals(listOf("three", "four"), bounded.map { it.content })
    }

    @Test
    fun historyTruncatesOldContentToCharacterBudget() {
        val bounded = ConversationHistory.bounded(
            listOf(ChatMessage(ChatRole.USER, "123456789")),
            ConversationLimits(maxHistoryMessages = 10, maxHistoryCharacters = 4)
        )
        assertEquals(1, bounded.size)
        assertTrue(bounded.single().content.length <= 4)
    }
}
