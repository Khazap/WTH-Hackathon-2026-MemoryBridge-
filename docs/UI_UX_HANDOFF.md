# UI/UX Handoff — MemoryKaki (MemoryBridge)

Audience: **frontend teammate** who owns UI/UX work on a dedicated frontend branch. This
document is the contract for that work: what exists, where it lives, what conventions to
follow, what must not change, and what visual work is still outstanding.

Status date: 2026-11-29

## 1. Product context (one paragraph)

MemoryKaki is a voice-first Android companion for elderly users, built around one shared
conversation controller (`ConversationController.kt`). The user speaks; the assistant
replies by voice (TTS) and can navigate to activities, call family, set reminders, and
launch the Kopitiam camera game. Touch is always available as a fallback, but **voice is
the primary interaction** — every visual decision should assume the user may be looking
at the screen while listening, not while reading.

A hardware dock (ESP32 + physical button + one blue LED, BLE) is integrated: the button
starts/stops recording through the same conversation path as the touchscreen. Do not
redesign interaction flows around the dock; it shares the on-screen state machine.

## 2. Repository layout for UI work

| Area | File(s) |
|---|---|
| Navigation / scaffold / dock wiring | `app/src/main/java/com/example/memorybridge/MainActivity.kt` (screen router lives here) |
| Companion conversation surface | `TalkScreen.kt` |
| Contextual assistant sheet (help on any screen) | `ContextAssistant.kt` |
| Context model feeding suggestions | `AssistantContext.kt` |
| Home / Games / hub screens | `MainActivity.kt` (Home), `GamesScreen.kt` |
| Kopitiam WebView game | `KopitiamScreen.kt` + `app/src/main/assets/kopitiam/index.html` (V7 HTML — integrate, do not restyle internally) |
| Reminiscence / memory / tree screens | `TreeScreens.kt` |
| Caregiver app (profile, family, reminders, activity, hardware) | `CaregiverScreen.kt` |
| Voice I/O (STT wrapper, TTS) | `VoiceConversation.kt` |
| Shared integration contracts (VoiceHost, CompanionState, activation) | `IntegrationContracts.kt` |
| Hardware dock (BLE) | `DockHardware.kt` + `HARDWARE_DOCK_SPEC.md` (confirmed contract — do not change UUIDs/payloads) |
| Otter companion illustration | `res/drawable-nodpi/memorykaki_otter.png` |

Unit tests that must stay green live in `app/src/test/java/com/example/memorybridge/`
(81 tests, including `RecordingBusTest`, `DockBleContractTest`, `AssistantContextTest`).

## 3. Current design language (keep consistent)

- Warm cream panels, high-contrast **teal** as the single emphasis colour.
- Large type: primary action labels ~19–22sp; state guidance subordinate but readable.
- Oversized touch targets: primary mic buttons 72dp (Talk) / 64dp (sheet) height.
- One stationary otter companion (`memorykaki_otter.png`) — no movement/animation of the
  character; a subtle state pulse on companion state is allowed, bouncing is not.
- Short-lived teal invitation bubble above the otter; no persistent overlapping boxes.
- Developer/internal labels (backend, proxy, source, state names) are **never** shown to
  the elderly user; they live in caregiver Profile settings or debug-only UI
  (`BuildConfig.DEBUG`).
- Elderly vs caregiver surfaces are separate: elderly screens stay minimal and
  task-focused; all management complexity is behind the caregiver PIN.

## 4. Interaction contracts you must not break

These are functional, not cosmetic. Restyle freely around them, but do not change the
flow:

1. **VoiceHost registration** — TalkScreen and ContextAssistantSheet each register a
   `VoiceHost` while composed; the hardware dock button and pet route through the active
   host. If you restructure these screens, the registration (and `onDispose` cleanup)
   must survive.
2. **RecordingBus** — `DockHardware.kt`'s shared mic-activity bus drives the dock LED.
   Any new mic entry point must still route through `VoiceInputController` so
   `RECORDING_ON/OFF` reflect genuine microphone state.
3. **Hardware session flow** — first dock press → spoken greeting → mic auto-opens after
   TTS; subsequent presses toggle record; auto-relisten (`relistenSignal`) is suppressed
   while `hardwareSessionActive`. Touchscreen continuous mode is unchanged.
4. **Confirmation before actions** — dialler/app-opening/activity navigation always
   require explicit yes/no confirmation (voice or touch). Never remove this.
5. **Kopitiam HTML** — the V7 game is a teammates' deliverable packaged as-is; visual
   changes inside the WebView are out of scope for the Android frontend branch.
6. **BLE contract** — UUIDs/payload strings in `DockBleContract` are confirmed with
   firmware (`HARDWARE_DOCK_SPEC.md`). Do not touch.

## 5. Known visual debt (suggested frontend backlog)

- The richer activity visuals currently cover P0 Hawker Centre and kopi; remaining games
  are functional prototypes awaiting a visual pass.
- Gentle completion sound is a system tone only; audio mix/volume needs a physical-device
  review (not purely visual, but adjacent).
- Sheet/dismiss animations and transitions are default Material motion; no custom
  choreography exists yet.
- Empty states for Memories/Family lists are functional text only.
- Dark theme is not supported (by design for this audience); keep it that way unless the
  team decides otherwise.

## 6. Outstanding manual verification (physical device required)

These cannot be verified on the emulator and were called out in
`DEVELOPMENT_PROGRESS.md`:

- Kopitiam camera round-trip incl. two-hand MediaPipe tracking performance.
- Subjective TTS loudness/clarity/voice selection; real microphone transcription
  accuracy; spoken multi-turn timing.
- Real photo picker selection and persistence across restart.
- Dock: pairing, reconnection, LED behaviour, two-press flow with real ESP32 firmware.

## 7. Verification gate (run before handing back)

PowerShell, from repo root:

```
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug
```

All three must pass (currently: 81/81 unit tests, lint clean). Emulator smoke target:
`Medium_Phone_API_37.0` AVD; install `app\build\outputs\apk\debug\app-debug.apk` and
force-stop before reinstall.
