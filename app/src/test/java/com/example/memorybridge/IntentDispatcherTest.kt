package com.example.memorybridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntentDispatcherTest {
    @Test
    fun mapsEveryCoreNavigationIntentToAnAllowListedRoute() {
        val expected = mapOf(
            CompanionIntent.OPEN_GAMES to Routes.GAMES,
            CompanionIntent.OPEN_HAWKER_GAME to Routes.HAWKER,
            CompanionIntent.OPEN_REMINISCENCE to Routes.REMINISCENCE,
            CompanionIntent.OPEN_FAMILY to Routes.FAMILY,
            CompanionIntent.OPEN_MEMORIES to Routes.MEMORIES,
            CompanionIntent.OPEN_PHONE_HELP to Routes.PHONE_HELP
        )
        expected.forEach { (intent, route) ->
            val result = ConversationalIntentDispatcher.dispatch(StructuredReply("Open?", intent))
            assertEquals(route, result.route)
            // A direct request is consent: it opens straight after the spoken reply.
            assertFalse(result.requiresConfirmation)
        }
    }

    @Test
    fun suggestionsAndFlaggedRepliesStillAskFirst() {
        val suggestion = ConversationalIntentDispatcher.dispatch(
            StructuredReply("How about a game?", CompanionIntent.SUGGEST_ACTIVITY, mapOf("activity" to "games"))
        )
        assertTrue(suggestion.requiresConfirmation)
        val flagged = ConversationalIntentDispatcher.dispatch(
            StructuredReply("Would you like to see your family?", CompanionIntent.OPEN_FAMILY, requiresConfirmation = true)
        )
        assertTrue(flagged.requiresConfirmation)
    }

    @Test
    fun naturalYesAndNoAnswers() {
        listOf("yes", "Yes please!", "ok lah", "sure, let's go", "can", "好的", "可以").forEach {
            assertEquals(it, true, ConfirmationWords.classify(it))
        }
        listOf("no", "No thanks.", "not now", "later lah", "don't want", "不要").forEach {
            assertEquals(it, false, ConfirmationWords.classify(it))
        }
        listOf("tell me about my daughter", "what is the weather", "").forEach {
            assertNull(it, ConfirmationWords.classify(it))
        }
        assertNull(ConfirmationWords.classify("yes I remember when we used to go to the market every single morning"))
    }

    @Test
    fun announcedActionsAreRepairedButQuestionsAreNot() {
        assertEquals(CompanionIntent.OPEN_GAMES, AnnouncedAction.repair(StructuredReply("Here we go, Mr Tan — opening your games now.")).intent)
        assertEquals(CompanionIntent.OPEN_FAMILY, AnnouncedAction.repair(StructuredReply("Okay, I'll open your family photos.")).intent)
        assertEquals(CompanionIntent.OPEN_KOPITIAM, AnnouncedAction.repair(StructuredReply("Opening the Kopitiam Memory Shop.")).intent)
        assertEquals(CompanionIntent.CHAT, AnnouncedAction.repair(StructuredReply("Would you like to play a game?")).intent)
        assertEquals(CompanionIntent.CHAT, AnnouncedAction.repair(StructuredReply("I enjoyed hearing about your family.")).intent)
        val call = StructuredReply("Opening the phone.", CompanionIntent.CALL_PERSON)
        assertEquals(call, AnnouncedAction.repair(call))
    }

    @Test
    fun chatNeverNavigates() {
        assertNull(ConversationalIntentDispatcher.dispatch(StructuredReply("Hello")).route)
    }

    @Test
    fun suggestionParameterIsValidated() {
        val result = ConversationalIntentDispatcher.dispatch(
            StructuredReply("Try kopi", CompanionIntent.SUGGEST_ACTIVITY, mapOf("activity" to "kopi"))
        )
        assertEquals(Routes.REMINISCENCE, result.route)
    }

    @Test
    fun familyPersonParameterTargetsOnlyTheSavedProfile() {
        val result = ConversationalIntentDispatcher.dispatch(
            StructuredReply(
                "Would you like to see Xiao Hui?",
                CompanionIntent.OPEN_FAMILY,
                mapOf("personName" to "Xiao Hui")
            )
        )
        assertEquals("${Routes.FAMILY}:Xiao%20Hui", result.route)
    }
}
