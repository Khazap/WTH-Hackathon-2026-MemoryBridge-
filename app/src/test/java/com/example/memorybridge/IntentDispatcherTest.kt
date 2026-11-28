package com.example.memorybridge

import org.junit.Assert.assertEquals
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
            assertTrue(result.requiresConfirmation)
        }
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
