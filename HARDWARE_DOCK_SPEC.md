# MemoryKaki Dock — Hardware Communication Specification (CONFIRMED)

Status: **confirmed** — this contract matches the hardware teammate's firmware. All
constants live in `app/src/main/java/com/example/memorybridge/DockHardware.kt`
(`object DockBleContract`) and can be changed in one place. Pairing and reconnection have
not yet been verified against physical hardware on the app side.

## Roles

- **ESP32 = BLE peripheral.** Advertises as `MemoryKaki`, accepts connection, notifies
  events, receives command writes. Drives the dock's single blue LED.
- **Android phone = BLE central.** Scans, connects, subscribes to events, writes commands.

## Device identification

Advertised device name: **`MemoryKaki`** (exact).

## Service and characteristics

| Item | UUID | Properties | Payload |
|---|---|---|---|
| Service | `12345678-1234-1234-1234-1234567890ab` | — | — |
| Event characteristic (ESP32 → phone) | `abcd1234-5678-90ab-cdef-1234567890ab` | notify | UTF-8 string, case-sensitive |
| Command characteristic (phone → ESP32) | `dcba4321-8765-09ba-fedc-0987654321ba` | write | UTF-8 string, case-sensitive |

All payload strings are **exact and case-sensitive**. The app never transmits hexadecimal
command codes.

## Incoming notifications (ESP32 → phone)

| String | Meaning |
|---|---|
| `START_RECORDING_REQUEST` | Button pressed — the app should start recording |
| `STOP_RECORDING_REQUEST` | Button pressed while recording — stop and submit |

## Outgoing writes (phone → ESP32)

| String | Meaning |
|---|---|
| `RECORDING_ON` | The microphone is genuinely recording (speech recognizer active) |
| `RECORDING_OFF` | Recording stopped (user stop, recognizer termination, or cancel) |
| `ERROR` | A pending recording request cannot be fulfilled right now |

`RECORDING_ON` is sent **only after** the microphone is genuinely active (the speech
recognizer reports ready). `RECORDING_OFF` is sent when recording stops, including when
the recognizer terminates by itself (no match, timeout, error). `ERROR` resolves a pending
`START_RECORDING_REQUEST` that cannot be fulfilled (e.g. microphone permission denied,
recognizer unavailable, or the assistant is mid-processing).

**There is no `READY` command.** The firmware determines app readiness through the
successful notification subscription (CCCD enable) on the event characteristic.

## Readiness and timeouts

The firmware must keep a `START_RECORDING_REQUEST` pending until it receives
`RECORDING_ON` or `ERROR`, with a timeout of **at least 20 seconds**: the app speaks a
short personalised greeting before the microphone opens, so the request may take a few
seconds to resolve. A shorter timeout must be coordinated with the app team.

## Button press behaviour (implemented on the phone)

First press with no active hardware conversation session:

1. The session initialises and gathers personal + current-screen context.
2. The assistant speaks a short personalised greeting while the request stays pending.
3. When the greeting speech finishes, the microphone opens automatically — the user never
   needs to press again after the initial greeting.

Subsequent presses in the same session:

- Press once → recording starts.
- Press again (`STOP_RECORDING_REQUEST`) → recording stops and the captured speech is
  submitted; the reply is spoken, then the assistant stays idle until the next press.
- Press while the assistant is speaking → TTS is interrupted, then recording starts.
- Press while the assistant is processing a reply → resolved with `ERROR`.

The greeting is spoken once per session; context is kept between recording turns, but the
microphone is never continuously active. The same recording state machine drives
touchscreen and hardware controls.

## LED

One **blue LED** (not RGB) on the dock, driven entirely by the firmware from the command
strings written by the app. Suggested mapping (final choice is the hardware teammate's):
`RECORDING_ON` → LED on; `RECORDING_OFF` → LED off; `ERROR` → fast blink.

## Reconnection

While dock support is enabled, the phone keeps scanning for `MemoryKaki` and reconnects
automatically after a connection drop (rescan every 3 seconds). The ESP32 should keep
advertising while idle so the phone can find it again.

## Debouncing

The ESP32 debounces the physical button before notifying. The phone additionally ignores
`START_RECORDING_REQUEST` events that arrive less than 800 ms apart, so a bouncing contact
can never activate the assistant twice.

## Android permissions

`BLUETOOTH_SCAN` (neverForLocation) and `BLUETOOTH_CONNECT` are requested at runtime
(Android 12+); legacy `BLUETOOTH`/`BLUETOOTH_ADMIN` are install-time (max SDK 30). If
permission is denied, dock support simply stays off and the touchscreen keeps working.

## Tests

`DockBleContractTest` verifies the contract at byte level: the exact ASCII/UTF-8 payload
bytes transmitted for each command, exact-case notification parsing (with trailing line
endings tolerated), rejection of wrong-case/unknown/wrong-direction payloads, and the
confirmed UUIDs and device name. `RecordingBusTest` covers the recording state machine
event idempotence, failure resolution, and the press gate.
