package com.example.memorybridge

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StoreCrudInstrumentedTest {
    @Test
    fun memoryAndFamilyCrudPersistAcrossStoreInstances() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val marker = "Codex fictional ${System.nanoTime()}"
        val first = Store(context)
        first.addMemory("Stories", marker, "A fictional persistence story", "content://fictional/photo")
        val memory = first.memories().first { it.title == marker }
        first.updateMemory(memory.id, "Family", "$marker edited", "Edited fictional story", null)
        first.addPerson(marker, "friend", "Fictional note", "content://fictional/person")
        val person = first.people().first { it.name == marker }
        first.updatePerson(person.id, "$marker edited", "neighbour", "Edited note", null)
        first.close()

        val reopened = Store(context)
        val persistedMemory = reopened.memories().firstOrNull { it.id == memory.id }
        val persistedPerson = reopened.people().firstOrNull { it.id == person.id }
        assertNotNull(persistedMemory)
        assertEquals("$marker edited", persistedMemory?.title)
        assertNull(persistedMemory?.photoUri)
        assertNotNull(persistedPerson)
        assertEquals("neighbour", persistedPerson?.relation)
        assertNull(persistedPerson?.photoUri)
        val retrieved = LocalRetriever.retrieve("Tell me about $marker edited", reopened.personalSnapshot())
        assertTrue(retrieved.items.any { it.content.contains("Edited fictional story") || it.label.contains(marker) })

        reopened.deleteMemory(memory.id)
        reopened.deletePerson(person.id)
        assertNull(reopened.memories().firstOrNull { it.id == memory.id })
        assertNull(reopened.people().firstOrNull { it.id == person.id })
        reopened.close()
    }
}
