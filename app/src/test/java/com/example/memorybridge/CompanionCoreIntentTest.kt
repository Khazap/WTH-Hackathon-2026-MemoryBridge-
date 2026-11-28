package com.example.memorybridge

import org.junit.Assert.assertEquals
import org.junit.Test

class CompanionCoreIntentTest {
    private val snapshot = PersonalSnapshot(
        name = "Mr Tan",
        occupation = "retired hawker",
        language = "English",
        memories = listOf(Memory(1, "Hobbies", "Making kopi", "I enjoy making kopi")),
        people = listOf(Person(1, "Mei Ling", "daughter", "Visits on Sundays"))
    )

    @Test fun routesGames() = assertIntent("I want to play a game", CompanionIntent.OPEN_GAMES)
    @Test fun routesReminiscence() = assertIntent("I miss making kopi", CompanionIntent.OPEN_REMINISCENCE)
    // Phase 7: calls to saved people now resolve to CALL_PERSON (confirmed, dialler only).
    @Test fun routesCallRequest() = assertIntent("Help me call my daughter", CompanionIntent.CALL_PERSON)
    @Test fun routesPhoneHelp() = assertIntent("How do I use the phone to message?", CompanionIntent.OPEN_PHONE_HELP)
    @Test fun routesFamily() = assertIntent("Tell me about Mei Ling", CompanionIntent.OPEN_FAMILY)
    @Test fun routesMemories() = assertIntent("Show my working life memories", CompanionIntent.OPEN_MEMORIES)
    @Test fun startsStorytelling() = assertIntent("I want to tell you a story", CompanionIntent.START_STORYTELLING)
    @Test fun suggestsActivity() = assertIntent("What should I do today", CompanionIntent.SUGGEST_ACTIVITY)

    private fun assertIntent(input: String, expected: CompanionIntent) {
        assertEquals(expected, Companion.reply(input, snapshot).intent)
    }
}
