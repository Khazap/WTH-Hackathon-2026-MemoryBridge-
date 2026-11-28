package com.example.memorybridge

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import java.util.UUID

/**
 * CONFIRMED dock communication contract (hardware teammate's firmware). All constants are
 * exact; the UUIDs and payload strings below are transmitted and parsed verbatim.
 *
 * Transport: Bluetooth Low Energy (GATT). The ESP32 acts as a peripheral advertising the
 * dock service; the Android app acts as the central.
 *
 *   - Device name:      "MemoryKaki" (exact advertised name)
 *   - Service UUID:     12345678-1234-1234-1234-1234567890ab
 *   - Event characteristic (notify, ESP32 → phone):
 *       abcd1234-5678-90ab-cdef-1234567890ab  — UTF-8 strings, case-sensitive:
 *       START_RECORDING_REQUEST, STOP_RECORDING_REQUEST
 *   - Command characteristic (write, phone → ESP32):
 *       dcba4321-8765-09ba-fedc-0987654321ba  — UTF-8 strings, case-sensitive:
 *       RECORDING_ON, RECORDING_OFF, ERROR
 *
 * The firmware treats a successful notification subscription (CCCD enable on the event
 * characteristic) as app readiness — there is deliberately no READY command.
 *
 * Debouncing: the ESP32 debounces the physical button before notifying. The phone
 * additionally ignores START_RECORDING_REQUEST events that arrive less than
 * [DockButtonGate.MIN_INTERVAL_MS] apart, so a bouncing contact can never activate the
 * assistant twice.
 *
 * Reconnection: while dock support is enabled, the phone keeps scanning for the dock and
 * reconnects automatically after a connection drop. The ESP32 should keep advertising
 * while idle so the phone can find it again.
 *
 * Android Bluetooth permissions are requested from the Caregiver "Hardware dock" section;
 * if denied or unavailable, dock support simply stays off and the touchscreen keeps working.
 */
object DockBleContract {
    /** Exact advertised device name, confirmed by the hardware teammate. */
    const val DEVICE_NAME = "MemoryKaki"

    val SERVICE_UUID: UUID = UUID.fromString("12345678-1234-1234-1234-1234567890ab")

    /** ESP32 event characteristic (notify): [EVENT_START_RECORDING_REQUEST], [EVENT_STOP_RECORDING_REQUEST]. */
    val EVENT_UUID: UUID = UUID.fromString("abcd1234-5678-90ab-cdef-1234567890ab")

    /** App command characteristic (write): [CMD_RECORDING_ON], [CMD_RECORDING_OFF], [CMD_ERROR]. */
    val COMMAND_UUID: UUID = UUID.fromString("dcba4321-8765-09ba-fedc-0987654321ba")

    // Incoming events (ESP32 → phone), exact and case-sensitive.
    const val EVENT_START_RECORDING_REQUEST = "START_RECORDING_REQUEST"
    const val EVENT_STOP_RECORDING_REQUEST = "STOP_RECORDING_REQUEST"

    // Outgoing commands (phone → ESP32), exact and case-sensitive. There is no READY
    // command: the firmware determines readiness through successful notification
    // subscription. Do not transmit hexadecimal command codes.
    const val CMD_RECORDING_ON = "RECORDING_ON"
    const val CMD_RECORDING_OFF = "RECORDING_OFF"
    const val CMD_ERROR = "ERROR"
}

/**
 * Parses raw notification bytes from the ESP32 event characteristic into a known event
 * string, or null for anything unrecognised (wrong direction, wrong case, malformed).
 * Pure logic, unit-tested. The strings are exact and case-sensitive; a trailing line
 * ending is tolerated.
 */
object DockEventParser {
    fun parse(value: ByteArray?): String? {
        if (value == null || value.isEmpty()) return null
        val event = value.toString(Charsets.UTF_8).trimEnd('\r', '\n')
        return when (event) {
            DockBleContract.EVENT_START_RECORDING_REQUEST,
            DockBleContract.EVENT_STOP_RECORDING_REQUEST -> event
            else -> null
        }
    }
}

/**
 * The one shared microphone-activity state machine for the app. Both the touchscreen
 * controls and the hardware dock button drive recording through their surfaces, and this
 * bus reports the genuine microphone state (not an assumed one) to whichever listeners are
 * attached — currently the dock (RECORDING_ON / RECORDING_OFF / ERROR commands).
 *
 * The bus is idempotent: repeated `started()` calls without an intervening `stopped()`
 * produce a single event, so a bouncing hardware press or a double recognizer callback can
 * never duplicate a command write.
 */
object RecordingBus {
    var onStateChanged: ((Boolean) -> Unit)? = null
    var onFailure: (() -> Unit)? = null

    var active: Boolean = false
        private set

    fun started() {
        if (active) return
        active = true
        onStateChanged?.invoke(true)
    }

    fun stopped() {
        if (!active) return
        active = false
        onStateChanged?.invoke(false)
    }

    /** A pending recording request could not be fulfilled (recognizer missing, permission denied). */
    fun failed() {
        stopped()
        onFailure?.invoke()
    }

    fun reset() {
        active = false
    }
}

/**
 * Duplicate-prevention for hardware button events. Pure logic, unit-tested: a START event is
 * only accepted if it arrives at least [MIN_INTERVAL_MS] after the previous accepted event.
 * This is on top of, not instead of, the ESP32-side debounce.
 */
class DockButtonGate {
    private var lastAcceptedAt = 0L

    fun accept(nowMs: Long): Boolean {
        if (nowMs - lastAcceptedAt < MIN_INTERVAL_MS) return false
        lastAcceptedAt = nowMs
        return true
    }

    fun reset() { lastAcceptedAt = 0L }

    companion object { const val MIN_INTERVAL_MS = 800L }
}

/**
 * One shared dock connection for the whole app. Owns the BLE link and exposes:
 *   - [onStartRecordingRequest] / [onStopRecordingRequest] for the physical button (routed
 *     by MainActivity into the SAME conversation controller; no second assistant is ever
 *     created),
 *   - [connected] as observable state for the Caregiver hardware section,
 *   - [sendRecordingOn] / [sendRecordingOff] / [reportError] to push the real microphone
 *     state to the dock (mirrors the shared [RecordingBus]). All writes are exact UTF-8
 *     strings on [DockBleContract.COMMAND_UUID].
 *
 * If Bluetooth or permissions are unavailable the connection stays disconnected and the
 * app continues normally on touchscreen. Nothing here records audio or holds the mic.
 */
class DockConnection(private val context: Context) {
    var connected by mutableStateOf(false)
        private set
    var enabled by mutableStateOf(false)
        private set

    var onStartRecordingRequest: (() -> Unit)? = null
    var onStopRecordingRequest: (() -> Unit)? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private val gate = DockButtonGate()
    private var adapter: BluetoothAdapter? = null
    private var gatt: BluetoothGatt? = null
    private var scanning = false
    private var commandCharacteristic: BluetoothGattCharacteristic? = null
    private var lastCommand: String? = null
    private var rescanRunnable: Runnable? = null

    /** True when the phone has the Bluetooth permissions needed for scanning/connecting. */
    fun hasPermissions(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        }
        return true // pre-Android-12 uses install-time Bluetooth permissions
    }

    fun enable() {
        if (!hasPermissions() || enabled) return
        enabled = true
        startScan()
    }

    fun disable() {
        enabled = false
        disconnect()
    }

    /** RECORDING_ON to the dock — call only when the microphone is genuinely recording. */
    fun sendRecordingOn() = writeCommand(DockBleContract.CMD_RECORDING_ON)

    /** RECORDING_OFF to the dock — recording stopped or the recognizer terminated. */
    fun sendRecordingOff() = writeCommand(DockBleContract.CMD_RECORDING_OFF)

    /** ERROR to the dock — a pending recording request cannot be fulfilled right now. */
    fun reportError() = writeCommand(DockBleContract.CMD_ERROR)

    /**
     * Writes one exact UTF-8 command string to the ESP32 command characteristic. Duplicate
     * writes of the same command are suppressed so a state that hasn't changed never spams
     * the dock.
     */
    @SuppressLint("MissingPermission")
    private fun writeCommand(command: String) {
        if (command == lastCommand) return
        lastCommand = command
        val characteristic = commandCharacteristic ?: return
        val payload = command.toByteArray(Charsets.UTF_8)
        // Permissions can be revoked while connected; fail soft (LED state is advisory).
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt?.writeCharacteristic(
                    characteristic, payload, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                )
            } else {
                @Suppress("DEPRECATION")
                characteristic.value = payload
                @Suppress("DEPRECATION")
                gatt?.writeCharacteristic(characteristic)
            }
        }
    }

    private fun adapterOrNull(): BluetoothAdapter? {
        if (adapter != null) return adapter
        val manager = context.getSystemService(BluetoothManager::class.java) ?: return null
        val current = manager.adapter ?: return null
        adapter = current
        return current
    }

    @SuppressLint("MissingPermission")
    private fun startScan() {
        val adapter = adapterOrNull() ?: return
        if (!enabled || scanning || !adapter.isEnabled || !hasPermissions()) return
        val scanner = adapter.bluetoothLeScanner ?: return
        val filters = listOf(
            ScanFilter.Builder()
                .setServiceUuid(ParcelUuid(DockBleContract.SERVICE_UUID))
                .build(),
            ScanFilter.Builder().setDeviceName(DockBleContract.DEVICE_NAME).build()
        )
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanning = true
        runCatching {
            scanner.startScan(filters, settings, scanCallback)
        }.onFailure { scanning = false }
    }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            if (!enabled || connected) return
            runCatching { adapterOrNull()?.bluetoothLeScanner?.stopScan(this) }
            scanning = false
            // Permissions can be revoked while a scan is in flight; fail soft, rescan later.
            runCatching { result.device.connectGatt(context, false, gattCallback) }
                .onFailure { scheduleRescan() }
        }

        override fun onScanFailed(errorCode: Int) {
            scanning = false
            scheduleRescan()
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (!enabled) { runCatching { gatt.close() }; return }
            when (newState) {
                BluetoothProfile.STATE_CONNECTED ->
                    runCatching { gatt.discoverServices() }.onFailure {
                        mainHandler.post { runCatching { gatt.disconnect() } }
                    }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    mainHandler.post {
                        connected = false
                        commandCharacteristic = null
                        lastCommand = null
                        gate.reset()
                        runCatching { gatt.close() }
                        if (this@DockConnection.gatt === gatt) this@DockConnection.gatt = null
                        scheduleRescan()
                    }
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (!enabled) { runCatching { gatt.close() }; return }
            val service = gatt.getService(DockBleContract.SERVICE_UUID)
            if (service == null) {
                mainHandler.post { runCatching { gatt.disconnect() } }
                return
            }
            val eventCharacteristic = service.getCharacteristic(DockBleContract.EVENT_UUID)
            val commandCharacteristic = service.getCharacteristic(DockBleContract.COMMAND_UUID)
            if (eventCharacteristic == null || commandCharacteristic == null) {
                mainHandler.post { runCatching { gatt.disconnect() } }
                return
            }
            // Subscribe to ESP32 events: the firmware treats this subscription as app
            // readiness (there is no READY command).
            gatt.setCharacteristicNotification(eventCharacteristic, true)
            val descriptor = eventCharacteristic.getDescriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"))
            if (descriptor != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                } else {
                    @Suppress("DEPRECATION")
                    descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    gatt.writeDescriptor(descriptor)
                }
            }
            mainHandler.post {
                connected = true
                this@DockConnection.gatt = gatt
                this@DockConnection.commandCharacteristic = commandCharacteristic
                // No READY/write on connect: the firmware determines readiness through the
                // notification subscription. Commands are sent on state changes only.
            }
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            if (characteristic.uuid != DockBleContract.EVENT_UUID) return
            val event = DockEventParser.parse(value) ?: return
            mainHandler.post {
                when (event) {
                    DockBleContract.EVENT_START_RECORDING_REQUEST ->
                        if (connected && gate.accept(System.currentTimeMillis())) {
                            onStartRecordingRequest?.invoke()
                        }
                    DockBleContract.EVENT_STOP_RECORDING_REQUEST ->
                        onStopRecordingRequest?.invoke()
                }
            }
        }

        @Deprecated("Deprecated by Android")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            @Suppress("DEPRECATION")
            onCharacteristicChanged(gatt, characteristic, characteristic.value ?: ByteArray(0))
        }
    }

    /** Automatic reconnection: retry scanning until the dock reappears or support is disabled. */
    private fun scheduleRescan() {
        if (!enabled) return
        val runnable = Runnable {
            rescanRunnable = null
            startScan()
        }
        rescanRunnable?.let { mainHandler.removeCallbacks(it) }
        rescanRunnable = runnable
        mainHandler.postDelayed(runnable, 3_000)
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        rescanRunnable?.let { mainHandler.removeCallbacks(it) }
        rescanRunnable = null
        if (scanning) runCatching { adapterOrNull()?.bluetoothLeScanner?.stopScan(scanCallback) }
        scanning = false
        gatt?.let { runCatching { it.disconnect(); it.close() } }
        gatt = null
        connected = false
        commandCharacteristic = null
        lastCommand = null
    }
}
