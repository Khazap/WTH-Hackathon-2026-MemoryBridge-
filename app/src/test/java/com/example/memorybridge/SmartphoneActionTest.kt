package com.example.memorybridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 7: validation of contextual smartphone assistance resolution. */
class SmartphoneActionTest {

    private val people = listOf(
        Person(1, "Mei Ling", "daughter", "Visits on Sundays.", null, "+65 9123 4567"),
        Person(2, "Xiao Hui", "granddaughter", "Loves drawing.", null, null),
        Person(3, "Dr Lim", "doctor", "Family clinic.", null, "+65 6777 1234")
    )

    @Test
    fun callResolvesSavedNameExactly() {
        val resolution = SmartphoneActionResolver.resolveCall("Mei Ling", people)
        assertTrue(resolution is SmartphoneResolution.Ready)
        resolution as SmartphoneResolution.Ready
        assertTrue(resolution.action is SmartphoneAction.CallPerson)
        assertEquals("Mei Ling", (resolution.action as SmartphoneAction.CallPerson).person.name)
    }

    @Test
    fun callExplainsMissingPhoneNumberWithoutInventingOne() {
        val resolution = SmartphoneActionResolver.resolveCall("Xiao Hui", people)
        assertTrue(resolution is SmartphoneResolution.NotAvailable)
    }

    @Test
    fun callWithoutNameAsksForClarificationWhenSeveralPeopleSaved() {
        val resolution = SmartphoneActionResolver.resolveCall(null, people)
        assertTrue(resolution is SmartphoneResolution.Ambiguous)
        assertEquals(people, (resolution as SmartphoneResolution.Ambiguous).options)
    }

    @Test
    fun callWithNoSavedPeopleExplainsGracefully() {
        val resolution = SmartphoneActionResolver.resolveCall("Mei Ling", emptyList())
        assertTrue(resolution is SmartphoneResolution.NotAvailable)
    }

    @Test
    fun relationKeywordMatchesGranddaughter() {
        val matched = SmartphoneActionResolver.matchPerson("granddaughter", people)
        assertEquals(listOf(people[1]), matched)
    }

    @Test
    fun relationKeywordMatchesDoctorForHealthcareContacts() {
        val matched = SmartphoneActionResolver.matchPerson("doctor", people)
        assertEquals(listOf(people[2]), matched)
    }

    @Test
    fun unknownRelationMatchesNobody() {
        assertEquals(emptyList<Person>(), SmartphoneActionResolver.matchPerson("auntie", people))
    }

    @Test
    fun appCatalogOnlyResolvesKnownApps() {
        assertEquals("whatsapp", AppCatalog.resolve("whatsapp")?.key)
        assertEquals("youtube", AppCatalog.resolve("YouTube")?.key)
        assertEquals("camera", AppCatalog.resolve("camera")?.key)
        assertEquals(null, AppCatalog.resolve("com.evil.stub"))
        assertEquals(null, AppCatalog.resolve(""))
        assertEquals(null, AppCatalog.resolve(null))
    }

    @Test
    fun offlineFallbackRecognisesCallRequestWithSavedPerson() {
        val snapshot = PersonalSnapshot("Mr Tan", "retired hawker", "English", emptyList(), people)
        val reply = Companion.reply("Can you call Mei Ling for me?", snapshot)
        assertEquals(CompanionIntent.CALL_PERSON, reply.intent)
        assertEquals("Mei Ling", reply.parameters["personName"])
    }

    @Test
    fun offlineFallbackRecognisesCallRequestByRelation() {
        val snapshot = PersonalSnapshot("Mr Tan", "retired hawker", "English", emptyList(), people)
        val reply = Companion.reply("I want to call my granddaughter", snapshot)
        assertEquals(CompanionIntent.CALL_PERSON, reply.intent)
        assertEquals("Xiao Hui", reply.parameters["personName"])
    }

    @Test
    fun offlineFallbackRecognisesOpenAppRequest() {
        val snapshot = PersonalSnapshot("Mr Tan", "retired hawker", "English", emptyList(), people)
        val reply = Companion.reply("Please open WhatsApp for me", snapshot)
        assertEquals(CompanionIntent.OPEN_APP, reply.intent)
        assertEquals("whatsapp", reply.parameters["app"])
    }

    @Test
    fun offlineFallbackRecognisesRemindersRequest() {
        val snapshot = PersonalSnapshot("Mr Tan", "retired hawker", "English", emptyList(), people)
        val reply = Companion.reply("What are my reminders today?", snapshot)
        assertEquals(CompanionIntent.VIEW_REMINDERS, reply.intent)
    }

    @Test
    fun dispatcherRoutesRemindersToTheReminderScreen() {
        val result = ConversationalIntentDispatcher.dispatch(
            StructuredReply("Here are your reminders.", CompanionIntent.VIEW_REMINDERS)
        )
        assertEquals(Routes.REMINDERS, result.route)
        assertTrue(result.requiresConfirmation)
    }
}
