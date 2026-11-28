package com.example.memorybridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 9 (context-aware assistance) unit tests. Pure JVM; no Android framework types.
 */
class AssistantContextTest {

    private val gamesScreen = AppScreenContext(Routes.GAMES)
    private val talkScreen = AppScreenContext(Routes.TALK)
    private val reminders = listOf(
        Reminder(1, "routine", "Morning kopi", "Make kopi at 8am", "08:00"),
        Reminder(2, "reminder", "Take medicine", "", null)
    )

    @Test
    fun screenNameIsFriendlyAndNeverNull() {
        assertEquals("the Play Games screen", gamesScreen.screenName)
        assertEquals("the Talk to Me screen", talkScreen.screenName)
        assertNotNull(AppScreenContext("unknown-route").screenName)
    }

    @Test
    fun promptLineNamesScreenActivityAndStepWithoutPrivateData() {
        val context = AppScreenContext(
            Routes.KOPITIAM, activity = "kopitiam", step = "preparing the drink"
        )
        val line = context.promptLine
        assertTrue(line.contains("Kopitiam Memory Shop"))
        assertTrue(line.contains("kopitiam"))
        assertTrue(line.contains("preparing the drink"))
    }

    @Test
    fun orientationRequestIsAnsweredLocallyWithoutNavigation() {
        listOf("What is this?", "I don't know what to do", "where am i", "I'm confused").forEach { input ->
            val reply = QuickReplies.resolve(input, gamesScreen, reminders)
            assertNotNull("resolves: $input", reply)
            assertEquals(ReplySource.LOCAL, reply!!.source)
            assertEquals(CompanionIntent.CHAT, reply.intent)
            assertTrue(reply.reply.contains("Play Games"))
        }
    }

    @Test
    fun backRequestNavigatesOnlyAwayFromTalk() {
        val reply = QuickReplies.resolve("take me back", gamesScreen, reminders)
        assertNotNull(reply)
        assertEquals(CompanionIntent.RETURN_TO_CONVERSATION, reply!!.intent)
        assertTrue(reply.requiresConfirmation)
        assertNull(QuickReplies.resolve("take me back", talkScreen, reminders))
    }

    @Test
    fun todayRequestSummarisesSavedReminders() {
        val reply = QuickReplies.resolve("What am I doing today?", talkScreen, reminders)
        assertNotNull(reply)
        assertEquals(CompanionIntent.VIEW_REMINDERS, reply!!.intent)
        assertTrue(reply.reply.contains("Morning kopi"))
        assertTrue(reply.reply.contains("Take medicine"))
    }

    @Test
    fun todayRequestExplainsWhenNothingIsSaved() {
        val reply = QuickReplies.resolve("What am I doing today?", talkScreen, emptyList())
        assertNotNull(reply)
        assertTrue(reply!!.reply.contains("Nothing is saved"))
    }

    @Test
    fun normalConversationIsNotInterceptedLocally() {
        assertNull(QuickReplies.resolve("I miss my daughter", talkScreen, reminders))
        assertNull(QuickReplies.resolve("tell me a story", gamesScreen, reminders))
        assertNull(QuickReplies.resolve("", talkScreen, reminders))
    }

    @Test
    fun todaySuggestionChipSubmitsExpectedMessage() {
        val talkSuggestions = ScreenCatalog.suggestions(Routes.TALK)
        assertTrue(talkSuggestions.any { it.message == "What am I doing today?" })
        assertTrue(ScreenCatalog.suggestions(Routes.GAMES).isEmpty().not())
        assertTrue(ScreenCatalog.suggestions(Routes.CAREGIVER).isEmpty())
    }

    @Test
    fun returnToConversationIntentDispatchesToTalk() {
        val dispatch = ConversationalIntentDispatcher.dispatch(
            StructuredReply("Okay.", CompanionIntent.RETURN_TO_CONVERSATION)
        )
        assertEquals(Routes.TALK, dispatch.route)
    }

    @Test
    fun gameEventParserAcceptsRealEventsAndRejectsEverythingElse() {
        assertEquals(
            KopitiamGameEvent("order", null, "kopi", "kaya"),
            KopitiamBridgeValidator.parseEvent("""{"type":"order","drink":"kopi","spread":"kaya"}""")
        )
        assertEquals(
            KopitiamGameEvent("stage", "coffee", null, null),
            KopitiamBridgeValidator.parseEvent("""{"type":"stage","stage":"coffee"}""")
        )
        assertEquals(
            KopitiamGameEvent("stage", "served", null, null),
            KopitiamBridgeValidator.parseEvent("""{"type":"stage","stage":"served"}""")
        )
        assertEquals(
            KopitiamGameEvent("help", null, null, null),
            KopitiamBridgeValidator.parseEvent("""{"type":"help"}""")
        )
        assertNull(KopitiamBridgeValidator.parseEvent("""{"type":"stage","stage":"unknown"}"""))
        assertNull(KopitiamBridgeValidator.parseEvent("""{"type":"navigate"}"""))
        assertNull(KopitiamBridgeValidator.parseEvent("not json"))
        assertNull(KopitiamBridgeValidator.parseEvent("""{"type":"${"x".repeat(300)}"}"""))
    }

    @Test
    fun gameEventParserBoundsFieldLengths() {
        val event = KopitiamBridgeValidator.parseEvent(
            """{"type":"order","drink":"${"k".repeat(80)}","spread":"kaya"}"""
        )
        assertNotNull(event)
        assertTrue(event!!.drink!!.length <= 40)
        assertNotEquals(80, event.drink!!.length)
    }
}
