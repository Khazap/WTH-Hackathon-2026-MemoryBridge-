package com.example.memorybridge

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalRagTest {
    private val meiLing = Person(1, "Mei Ling", "daughter", "She visits on Sundays.")
    private val workMemory = Memory(1, "Working life", "Chicken rice stall", "I ran a chicken rice stall for thirty years.")
    private val snapshot = PersonalSnapshot(
        name = "Mr Tan",
        occupation = "retired hawker",
        language = "English",
        memories = listOf(workMemory),
        people = listOf(meiLing)
    )

    @Test
    fun occupationQueryRetrievesProfileAndWorkMemory() {
        val result = LocalRetriever.retrieve("What was my former occupation?", snapshot)
        assertTrue(result.promptText.contains("retired hawker"))
        assertTrue(result.items.any { it.stableId == "memory:1" })
    }

    @Test
    fun familyNameRetrievesCorrectPerson() {
        val result = LocalRetriever.retrieve("Who is Mei Ling?", snapshot)
        assertTrue(result.items.any { it.kind == ContextKind.PERSON && it.label == "Mei Ling" })
        assertTrue(result.promptText.contains("daughter"))
    }

    @Test
    fun newlyAddedMemoryAppearsInNextFreshSnapshot() {
        val added = Memory(2, "Hobbies", "Red bicycle", "I rode a red bicycle by the river.")
        val result = LocalRetriever.retrieve("Tell me about my red bicycle", snapshot.copy(memories = snapshot.memories + added))
        assertTrue(result.items.any { it.stableId == "memory:2" })
    }

    @Test
    fun deletedMemoryIsNotReturnedFromNextFreshSnapshot() {
        val result = LocalRetriever.retrieve("Tell me about my chicken rice stall", snapshot.copy(memories = emptyList()))
        assertFalse(result.items.any { it.kind == ContextKind.MEMORY })
        assertTrue(result.promptText.contains("Do not invent"))
    }

    @Test
    fun unknownMemoryDoesNotRetrieveUnrelatedMemory() {
        val result = LocalRetriever.retrieve("Did I own a blue aeroplane?", snapshot)
        assertFalse(result.items.any { it.kind == ContextKind.MEMORY })
    }

    @Test
    fun incidentalPersonNoteWordDoesNotAnswerUnknownMemory() {
        val result = LocalRetriever.retrieve("Do I remember Mooncake Sundays?", snapshot)
        assertFalse(result.items.any { it.kind == ContextKind.PERSON })
        assertTrue(result.promptText.contains("Do not invent"))
    }
}
