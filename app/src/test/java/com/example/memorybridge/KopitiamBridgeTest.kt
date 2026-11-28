package com.example.memorybridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 8 tests: the Kopitiam Memory Shop WebView integration.
 *
 * Covers the completion-payload validation (the only data that crosses the narrow
 * native bridge from the game page into app data) and intent routing for the game.
 */
class KopitiamBridgeTest {

    private val payload = """
        {"activity":"kopitiam","score":4,"status":"completed",
         "drink":"kopi-o","spread":"kaya"}
    """.trimIndent()

    @Test
    fun validCompletionParses() {
        val result = KopitiamBridgeValidator.parseCompletion(payload)
        assertEquals(KopitiamResult(4, "kopi-o", "kaya"), result)
    }

    @Test
    fun zeroScoreIsStillAValidCompletion() {
        val result = KopitiamBridgeValidator.parseCompletion(
            """{"activity":"kopitiam","score":0,"status":"completed","drink":"teh","spread":"butter"}"""
        )
        assertEquals(KopitiamResult(0, "teh", "butter"), result)
    }

    @Test
    fun otherActivitiesAreRejected() {
        assertNull(
            KopitiamBridgeValidator.parseCompletion(
                """{"activity":"hawker","score":4,"status":"completed","drink":"a","spread":"b"}"""
            )
        )
    }

    @Test
    fun nonCompletedStatusIsRejected() {
        assertNull(
            KopitiamBridgeValidator.parseCompletion(
                """{"activity":"kopitiam","score":4,"status":"abandoned","drink":"a","spread":"b"}"""
            )
        )
    }

    @Test
    fun scoresOutsideZeroToFourAreRejected() {
        val mk = { score: Int ->
            """{"activity":"kopitiam","score":$score,"status":"completed","drink":"a","spread":"b"}"""
        }
        assertNull(KopitiamBridgeValidator.parseCompletion(mk(-1)))
        assertNull(KopitiamBridgeValidator.parseCompletion(mk(5)))
    }

    @Test
    fun missingFieldsAreRejected() {
        assertNull(KopitiamBridgeValidator.parseCompletion("""{"activity":"kopitiam","status":"completed"}"""))
        assertNull(KopitiamBridgeValidator.parseCompletion("{}"))
        assertNull(KopitiamBridgeValidator.parseCompletion(""))
    }

    @Test
    fun oversizePayloadsAreRejected() {
        val big = """{"activity":"kopitiam","score":1,"status":"completed","drink":"a","spread":"b","pad":"${"x".repeat(700)}"}"""
        assertNull(KopitiamBridgeValidator.parseCompletion(big))
    }

    @Test
    fun longFieldValuesAreTruncatedNotFatal() {
        val result = KopitiamBridgeValidator.parseCompletion(
            """{"activity":"kopitiam","score":1,"status":"completed","drink":"${"k".repeat(80)}","spread":"kaya"}"""
        )
        assertEquals(40, result?.drink?.length)
    }

    @Test
    fun malignedPayloadsFromThePageCannotCrashValidation() {
        assertNull(KopitiamBridgeValidator.parseCompletion("not json at all"))
        assertNull(KopitiamBridgeValidator.parseCompletion("""{"activity":"kopitiam","score":"four","status":"completed","drink":"a","spread":"b"}"""))
    }

    @Test
    fun detailsDescribeTheOrderWithoutUnsafeContent() {
        val details = KopitiamBridgeValidator.details(KopitiamResult(2, "kopi", "kaya"))
        assertEquals("order: kopi / kaya", details)
    }

    @Test
    fun openKopitiamIntentRoutesToTheGame() {
        val dispatched = ConversationalIntentDispatcher.dispatch(
            StructuredReply("Opening the Kopitiam Memory Shop.", CompanionIntent.OPEN_KOPITIAM)
        )
        assertEquals(Routes.KOPITIAM, dispatched.route)
        assertTrue(dispatched.requiresConfirmation)
    }

    @Test
    fun suggestionParametersCanRouteToKopitiam() {
        val dispatched = ConversationalIntentDispatcher.dispatch(
            StructuredReply(
                "How about the coffee shop game?",
                CompanionIntent.SUGGEST_ACTIVITY,
                parameters = mapOf("activity" to "kopitiam")
            )
        )
        assertEquals(Routes.KOPITIAM, dispatched.route)
    }

    @Test
    fun offlineFallbackRecognisesKopitiamRequests() {
        val reply = Companion.reply("open the memory shop", PersonalSnapshot("Mr Tan", "retired hawker", "English", emptyList(), emptyList()))
        assertEquals(CompanionIntent.OPEN_KOPITIAM, reply.intent)
        assertTrue(reply.requiresConfirmation)
    }
}
