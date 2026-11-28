package com.example.memorybridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Recording state machine + hardware press-gate tests. Pure JVM; no Android framework types.
 */
class RecordingBusTest {

    private fun freshBus(): RecordingBus {
        RecordingBus.reset()
        RecordingBus.onStateChanged = null
        RecordingBus.onFailure = null
        return RecordingBus
    }

    @Test
    fun `started then stopped emits exactly one on and one off event`() {
        val bus = freshBus()
        val events = mutableListOf<Boolean>()
        bus.onStateChanged = { events.add(it) }

        bus.started()
        bus.stopped()

        assertEquals(listOf(true, false), events)
        assertFalse(bus.active)
    }

    @Test
    fun `duplicate started calls emit a single event`() {
        val bus = freshBus()
        var count = 0
        bus.onStateChanged = { count++ }

        bus.started()
        bus.started()
        bus.started()

        assertEquals(1, count)
        assertTrue(bus.active)
    }

    @Test
    fun `duplicate stopped calls emit a single event`() {
        val bus = freshBus()
        bus.started()
        var count = 0
        bus.onStateChanged = { count++ }

        bus.stopped()
        bus.stopped()

        assertEquals(1, count)
    }

    @Test
    fun `stopped when never started emits no event`() {
        val bus = freshBus()
        var count = 0
        bus.onStateChanged = { count++ }

        bus.stopped()

        assertEquals(0, count)
        assertFalse(bus.active)
    }

    @Test
    fun `failed stops recording and invokes failure listener`() {
        val bus = freshBus()
        bus.started()
        val events = mutableListOf<Boolean>()
        var failures = 0
        bus.onStateChanged = { events.add(it) }
        bus.onFailure = { failures++ }

        bus.failed()

        assertEquals(listOf(false), events)
        assertEquals(1, failures)
        assertFalse(bus.active)
    }

    @Test
    fun `failed without a prior start still invokes failure listener`() {
        val bus = freshBus()
        var failures = 0
        bus.onFailure = { failures++ }

        bus.failed()

        assertEquals(1, failures)
        assertFalse(bus.active)
    }

    @Test
    fun `button press gate rejects presses inside the minimum interval`() {
        val gate = DockButtonGate()

        assertTrue(gate.accept(1_000L))
        assertFalse(gate.accept(1_400L)) // 400ms later — duplicate press, rejected
        assertTrue(gate.accept(2_000L))  // 1000ms later — accepted
    }

    @Test
    fun `button press gate reset accepts the next press immediately`() {
        val gate = DockButtonGate()

        assertTrue(gate.accept(1_000L))
        gate.reset()
        assertTrue(gate.accept(1_100L))
    }
}
