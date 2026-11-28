package com.example.memorybridge

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Byte-level BLE contract tests: the exact bytes written to the ESP32 command
 * characteristic and the exact notification bytes parsed from the ESP32 event
 * characteristic. Verifies UTF-8 payloads (no hexadecimal command codes) and exact,
 * case-sensitive strings, per the hardware teammate's confirmed firmware.
 */
class DockBleContractTest {

    // ---- Transmitted bytes (phone → ESP32, on the command characteristic) ----

    @Test
    fun `RECORDING_ON transmits exactly these ASCII bytes`() {
        assertArrayEquals(
            byteArrayOf(82, 69, 67, 79, 82, 68, 73, 78, 71, 95, 79, 78), // "RECORDING_ON"
            DockBleContract.CMD_RECORDING_ON.toByteArray(Charsets.UTF_8)
        )
    }

    @Test
    fun `RECORDING_OFF transmits exactly these ASCII bytes`() {
        assertArrayEquals(
            byteArrayOf(82, 69, 67, 79, 82, 68, 73, 78, 71, 95, 79, 70, 70), // "RECORDING_OFF"
            DockBleContract.CMD_RECORDING_OFF.toByteArray(Charsets.UTF_8)
        )
    }

    @Test
    fun `ERROR transmits exactly these ASCII bytes`() {
        assertArrayEquals(
            byteArrayOf(69, 82, 82, 79, 82), // "ERROR"
            DockBleContract.CMD_ERROR.toByteArray(Charsets.UTF_8)
        )
    }

    @Test
    fun `command payload byte lengths match the strings`() {
        assertEquals(12, DockBleContract.CMD_RECORDING_ON.toByteArray(Charsets.UTF_8).size)
        assertEquals(13, DockBleContract.CMD_RECORDING_OFF.toByteArray(Charsets.UTF_8).size)
        assertEquals(5, DockBleContract.CMD_ERROR.toByteArray(Charsets.UTF_8).size)
    }

    // ---- Received notification parsing (ESP32 → phone, on the event characteristic) ----

    @Test
    fun `parses START_RECORDING_REQUEST notification bytes`() {
        assertEquals(
            "START_RECORDING_REQUEST",
            DockEventParser.parse("START_RECORDING_REQUEST".toByteArray(Charsets.UTF_8))
        )
    }

    @Test
    fun `parses STOP_RECORDING_REQUEST notification bytes`() {
        assertEquals(
            "STOP_RECORDING_REQUEST",
            DockEventParser.parse("STOP_RECORDING_REQUEST".toByteArray(Charsets.UTF_8))
        )
    }

    @Test
    fun `tolerates a trailing line ending on notifications`() {
        assertEquals(
            "START_RECORDING_REQUEST",
            DockEventParser.parse("START_RECORDING_REQUEST\r\n".toByteArray(Charsets.UTF_8))
        )
    }

    @Test
    fun `rejects lowercase or wrong-case notifications`() {
        assertNull(DockEventParser.parse("start_recording_request".toByteArray(Charsets.UTF_8)))
        assertNull(DockEventParser.parse("Start_Recording_Request".toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun `rejects unknown notifications`() {
        assertNull(DockEventParser.parse("READY".toByteArray(Charsets.UTF_8)))
        assertNull(DockEventParser.parse("RECORDING_ON".toByteArray(Charsets.UTF_8))) // wrong direction
        assertNull(DockEventParser.parse("hello".toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun `rejects empty or null notifications`() {
        assertNull(DockEventParser.parse(null))
        assertNull(DockEventParser.parse(ByteArray(0)))
    }

    // ---- Confirmed UUIDs and device name ----

    @Test
    fun `contract UUIDs and device name match the confirmed firmware`() {
        assertEquals("MemoryKaki", DockBleContract.DEVICE_NAME)
        assertEquals("12345678-1234-1234-1234-1234567890ab", DockBleContract.SERVICE_UUID.toString())
        assertEquals("abcd1234-5678-90ab-cdef-1234567890ab", DockBleContract.EVENT_UUID.toString())
        assertEquals("dcba4321-8765-09ba-fedc-0987654321ba", DockBleContract.COMMAND_UUID.toString())
    }
}
