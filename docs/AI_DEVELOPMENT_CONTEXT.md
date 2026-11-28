# AI Development Context — MemoryKaki (MemoryBridge)

This document gives an AI coding agent complete context to work on this repository
without reading the development history. Everything described here exists in the code.
Last updated: 2026-11-29.

## 1. Product overview

MemoryKaki is a **voice-first Android companion app for elderly users** (Singapore
context), built for a hackathon demo. One shared AI assistant ("MemoryKaki", an otter
persona) talks with the user, answers conversationally, suggests and launches
activities, helps with the smartphone, calls family, sets/reads reminders, and tells
stories from saved memories. A caregiver app (PIN-gated, same APK) manages the person's
profile, family records, memories, reminders and monitors recent activity. A separate
ESP32 hardware **dock** (physical button + blue LED over BLE) can start/stop the
assistant by button press.

Core design rules baked into the code:

- **Voice is primary; touch is fallback.** Everything must work by voice; nothing
  depends on reading.
- **The assistant is one shared instance.** Every entry point (touchscreen mic, pet,
  dock button, notification) routes to the same `ConversationController`.
- **Explicit confirmation before sensitive actions** (dialler, app opening, activity
  navigation, saving stories). The assistant never performs these silently.
- **No fabricated data.** Phone numbers and names come from saved records only; the
  assistant never invents contacts.
- **Local-first.** Data is on-device SQLite; camera video never leaves the WebView.

## 2. Users and user problems

- **Elderly user (primary):** may be lonely, unfamiliar with smartphones, needs large
  controls, spoken guidance, one instruction at a time, and reassurance. Demo persona:
  "Mr Tan" (seeded fictional data, see `Store.seed()`).
- **Caregiver (secondary):** family member who configures profile, family records with
  phone numbers, memories/stories, reminders, and reviews recent activity. Wants
  reassurance the elderly user is engaged and safe.
- Problems solved: isolation (proactive companion, conversation), unfamiliar phone UI
  (voice-controlled actions + curated app catalog), memory loss (reminiscence games,
  saved life stories read back), missed medication/appointments (caregiver-managed
  reminders).

## 3. Current product scope

In the app today: conversation with AI companion (online LLM — Tuas AI called directly from the app,
or the local proxy when no key is set; no offline fallback), contextual in-activity help sheet, games hub (Hawker Centre, Kopitiam
camera game, Neighbourhood Shop, Home Kitchen, Garden, Match the Pairs, Remember the
Order, Spot the Difference, Sums, Word Recall, Movement Memories), life-memories tree,
family records with dialler integration, reminders, phone help (curated app catalog),
proactive pet invitations, caregiver mode (profile/family/reminders/activity tabs),
BLE dock support, English + Mandarin configuration (Hokkien unsupported).

## 4. Technology stack

- **App:** Kotlin, Jetpack Compose (Material 3), single-activity
  (`MainActivity`), min/target SDK per `app/build.gradle.kts`.
- **Storage:** on-device SQLite (`Store.kt`, `SQLiteOpenHelper`), no network storage.
- **AI backend:** local Node.js proxy (`backend/server.mjs`) exposing an
  OpenAI-compatible `/v1/chat` endpoint; the model/provider is configured in the
  gitignored `backend/.env` (`LLM_API_KEY`, `LLM_MODEL`, `LLM_ENDPOINT`). The proxy
  adds the system prompt from `backend/prompt.mjs` and enforces a strict JSON reply
  schema. **Never commit a real `.env`.**
- **Speech:** Android `SpeechRecognizer` (STT) + `TextToSpeech` (TTS) wrappers in
  `VoiceConversation.kt`.
- **Computer vision:** Google MediaPipe Hands (tasks-vision) inside the Kopitiam
  WebView; model + wasm bundled in assets (see §12).
- **Hardware:** BLE central (`DockHardware.kt`) talking to an ESP32 peripheral.
- **Tests:** JUnit (JVM) unit tests; plain `node --test` for the backend.

## 5. Repository structure

```
app/src/main/java/com/example/memorybridge/
  MainActivity.kt            — activity, navigation, dock wiring, Home screen
  ConversationController.kt  — THE conversation state machine (see §7)
  CompanionModels.kt         — ChatMessage, ChatRole, ConversationSnapshot, etc.
  IntegrationContracts.kt    — CompanionState, CompanionActivation, VoiceHost,
                               ConversationalIntentDispatcher contracts
  TalkScreen.kt              — Talk surface (voice conversation UI)
  ContextAssistant.kt        — contextual assistant sheet (help on any screen)
  AssistantContext.kt        — screen-context model + suggestion chips + QuickReplies
  VoiceConversation.kt       — VoiceInputController (STT) + SpeechOutput (TTS)
  Inference.kt               — ProxyInferenceClient + StructuredReplyParser
  DirectInference.kt         — DirectInferenceClient (Tuas AI, key from local.properties)
  CompanionPrompt.kt         — system prompt (copy of backend/prompt.mjs)
  AssistantMessages.kt       — spoken lines when the AI is unreachable or switched off
  LocalRag.kt                — local retrieval over saved memories/family
  SmartphoneActions.kt       — curated CALL_PERSON / OPEN_APP catalog + validation
  GamesScreen.kt             — games hub
  KopitiamScreen.kt          — WebView host for the Kopitiam camera game
  TreeScreens.kt             — life-memories tree, family, memory detail screens
  CaregiverScreen.kt         — caregiver mode (profile/family/reminders/activity)
  DockHardware.kt            — BLE contract, DockConnection, RecordingBus
  PetService.kt, ProactiveCompanion.kt — overlay pet + scheduled invitations
  Store.kt                   — SQLite persistence + demo seed
backend/                     — Node.js LLM proxy (server.mjs, prompt.mjs, lib.mjs)
app/src/main/assets/kopitiam/index.html — the Kopitiam game (V4-era, see §12)
app/src/test/java/com/example/memorybridge/ — JVM unit tests (all pass)
docs/                        — handoff documentation (this folder)
HARDWARE_DOCK_SPEC.md        — confirmed BLE contract with the ESP32
DEVELOPMENT_PROGRESS.md     — development history
```

## 6. Navigation architecture

Single `ComponentActivity` (`MainActivity`) with a hand-rolled route enum
(`Routes` in `MainActivity.kt`): `home`, `talk`, `games`, `memories`, `family`,
`phone_help`, `caregiver`, `hawker`, `reminiscence`, `reminders`, `kopitiam`.
Navigation state is a `mutableStateOf` route + back stack handled in composables
(`BackHandler`). Bottom bar: MemoryKaki (home), More, Caregiver. The "More" panel
reveals Games/Memories/Family/Reminders entries. The assistant navigates via the
validated `ConversationalIntentDispatcher` (`IntegrationContracts.kt`) — never by raw
string; activities launched from Talk return to Talk with history retained.
`AssistantContextHolder.current` tracks the current screen so contextual help knows
where the user is.

## 7. State-management architecture

- **`ConversationController`** (`ConversationController.kt`) is the single source of
  truth for the conversation: message list, `companionState`
  (`IDLE/LISTENING/PROCESSING/SPEAKING/ERROR`), pending action (route /
  smartphone action / clarification), yes/no confirmation handling, story capture
  consent, and the hardware-session flags (`hardwareSessionActive`,
  `listenAfterSpeech`). All Compose surfaces observe it.
- **`VoiceHost` registry** (`IntegrationContracts.kt`): whichever conversation surface
  is on screen (TalkScreen or the ContextAssistant sheet) registers a `VoiceHost`
  (start listening / stop-and-submit / stop session). External triggers (dock button,
  pet) call into the active host — this is how there is only ever one assistant.
- **`RecordingBus`** (`DockHardware.kt`): app-wide microphone-activity state.
  `VoiceInputController` fires `started()/stopped()/failed()` at genuine ASR events;
  listeners translate to dock commands. Idempotent — duplicate events are suppressed.
- **`CompanionActivation`**: shared activation intent path for Talk button, pet,
  notifications and the dock. Screen activation and microphone activation are
  deliberately distinct.

## 8. AI conversation pipeline

Flow per turn: STT result text → `ConversationController.submit()` →
`AssistantContext`/QuickReplies local intercept (self-contained requests like "what am
I doing today" are answered locally) → if an action is pending, yes/no intent
resolution (`respondToPendingAction`) → otherwise LLM call. Online:
`ProxyInferenceClient` (`Inference.kt`) POSTs to
`{proxyBaseUrl}/v1/chat` (base URL from `BuildConfig.MEMORYBRIDGE_PROXY_URL`,
default `http://127.0.0.1:8787`; use `adb reverse tcp:8787 tcp:8787` for the
emulator). The reply is a strict JSON envelope (see `backend/prompt.mjs`) parsed by
`StructuredReplyParser` into speech text + optional intent action. There is no offline fallback: if the AI is unreachable or the caregiver has switched
online AI off, the assistant speaks a short message from `AssistantMessages`.
With `TUAS_API_KEY` set in `local.properties`, `DirectInferenceClient` calls
`https://cloud.tuas.ai/v1/chat/completions` directly (model `TUAS_MODEL`). Actions are validated by
`ConversationalIntentDispatcher` before navigation; sensitive actions require spoken
or touched confirmation.

## 9. Speech recognition and TTS pipeline

`VoiceConversation.kt`:
- **`VoiceInputController`** wraps `SpeechRecognizer` (one-shot), with explicit
  silence windows (`EXTRA_SPEECH_INPUT_*_MILLIS`), duplicate-start guarding, and
  controlled error fallbacks (permission/network/no-match → spoken message + text
  fallback hint). `stop()` finalizes and submits the captured phrase.
- **`SpeechOutput`** (`rememberSpeechOutput`) wraps `TextToSpeech` with navigation
  audio stream, transient audio focus, best installed non-network voice, 0.88x rate.
- Mic/TTS mutex: `beginListening()` refuses while SPEAKING; TTS is stopped before the
  recognizer starts.
- Hardware sessions: automatic relistening is suppressed (`relistenSignal` is gated on
  `!hardwareSessionActive`); each recording turn is button-press initiated.

## 10. Contextual guidance architecture

`AssistantContext.kt` builds an `AppScreenContext` (current route, activity in
progress, progress counters, nearby suggestions) from `AssistantContextHolder`.
`ContextAssistant.kt` renders a bottom sheet with screen-aware suggestion chips,
spoken guidance and mic access; QuickReplies intercept simple intents locally. The
sheet opens over any screen without resetting activity progress (state lives in the
activity screens, above the sheet in the composition).

## 11. Data models and persistence

`Store.kt` (SQLite, schema v3, non-destructive migrations):
- `profile` key/value (name, language, pin, online_ai consent, dock_enabled, ...).
- `person`: family records (name, relation, note, phone, photo URI).
- `memory`/life-story records with local photo URIs; story save requires explicit
  consent.
- `reminder`: caregiver-managed routines/reminders/appointments.
- `activity_event`: append-only completion records (id, activity, status, score
  0–4, timestamp) — usage record only, never medical.
- First launch seeds fictional demo persona "Mr Tan" (`seed()`).
Caregiver PIN: `profile['pin']` else `"1234"` (demo gate, not security).

## 12. Computer vision architecture (Kopitiam)

The Kopitiam experience is native MemoryKaki UI (`KopitiamScreen.kt`): a start screen
(hear/show the order, choose hands or touch, gesture guide), a play screen (stage progress,
one spoken instruction at a time, "Or tap" touch helpers, one big Next/Serve button) and a
result screen (per-check score, memory prompt, Another order / Back to MemoryKaki).

Only the play board is still the teammate's V7 page (`app/src/main/assets/kopitiam/index.html`)
in a WebView served from `https://appassets.androidplatform.net` (`allowFileAccess` off). It is
loaded with `?embedded=1`, and `assets/kopitiam/embed.js` (loaded after V7, mechanics untouched)
hides V7's own chrome, reports state, and accepts commands:
- events → `MemoryKakiAndroid.onGuide` (stage, step title/text, touch helpers, camera status,
  order) and `onResult` (checks); parsed strictly by `KopitiamEmbedParser`.
- commands ← `MemoryKakiPage.newOrder/begin/next/reset/action(i)/cameraOn/cameraOff/hush/stop`.

`KopitiamContract.kt` defines this seam (`KopitiamBoard`, `KopitiamGuide`, `KopitiamOutcome`).
Option B — a native board with CameraX + MediaPipe Android — only needs to implement
`KopitiamBoard` and emit the same values; the screens do not change. MediaPipe Hands (two
hands, GPU with CPU fallback) runs from bundled assets; camera video never leaves the WebView.
Completion still crosses `MemoryKakiAndroid.onGameComplete` (validated in `KopitiamBridgeTest`)
before an `activity_event` is recorded. Note: Android WebView resolves CSS `vh` at load time
(0 while hidden), so embed.js sizes the board from `window.innerHeight`.

## 13. BLE communication contract (confirmed with hardware teammate)

All in `DockHardware.kt` (`object DockBleContract`) and documented in
`HARDWARE_DOCK_SPEC.md`. Device name `MemoryKaki`; service
`12345678-1234-1234-1234-1234567890ab`; event characteristic (notify)
`abcd1234-5678-90ab-cdef-1234567890ab`; command characteristic (write)
`dcba4321-8765-09ba-fedc-0987654321ba`. Payloads are exact case-sensitive UTF-8
strings. Incoming: `START_RECORDING_REQUEST`, `STOP_RECORDING_REQUEST`. Outgoing:
`RECORDING_ON` (only when the mic genuinely records), `RECORDING_OFF`, `ERROR`. No
READY command — firmware treats notification subscription as readiness. One blue LED
(not RGB). Dock press flow: first press → session + spoken greeting → mic auto-opens
after TTS; second press → stop + submit; press while SPEAKING → interrupt and record;
press while PROCESSING → `ERROR`. Byte-level tests in `DockBleContractTest`.

## 14. Backend API configuration

Run locally: `cd backend && npm install && cp .env.example .env` (fill
`LLM_API_KEY`/`LLM_MODEL`/`LLM_ENDPOINT`), `npm start` (port 8787, loopback).
Emulator: `adb reverse tcp:8787 tcp:8787`. The proxy injects `backend/prompt.mjs`
(persona, confirmation rules, intent vocabulary) and enforces the JSON reply schema.
Tests: `npm test` (5 backend tests). This is a demo service — do not expose publicly.

## 15. Setup and execution instructions

1. Open the repo in Android Studio; let Gradle sync (JDK 17+).
2. Build/run: `.\gradlew.bat assembleDebug` (Windows) and install
   `app\build\outputs\apk\debug\app-debug.apk`, or run the `app` configuration.
3. Emulator: AVD `Medium_Phone_API_37.0` works; mic recognizes silence-only, so
   expect controlled STT errors on emulator (real device needed for true audio).
4. For online AI: start the backend proxy (see §14) + `adb reverse`.
5. Debug-only "Simulate dock button" lives in Caregiver → Profile (simulates the BLE
   button without hardware).

## 16. Test commands

```
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug   # app gate (81 tests)
cd backend; npm test; node --check server.mjs             # backend
```
Current state: 81/81 JVM tests pass, lint clean, backend 5/5.

## 17. Known limitations

- No physical ESP32 verified on the app side — BLE pairing/GATT/LED and the two-press
  flow are implemented and unit-tested but not hardware-verified.
- Emulator cannot exercise real STT/TTS quality; Mandarin voice availability
  unverified; Hokkien unsupported.
- The demo caregiver PIN (1234) is a convenience gate, not security.
- Kopitiam game keeps its standalone-prototype UI inside the WebView (P0 UX issue).
- Usability problems observed in user testing are catalogued in
  docs/UX_ISSUES_AND_PRIORITIES.md — they are real and need fixing.

## 18. Implementation boundaries

- Never weaken: explicit confirmation for sensitive actions, curated
  `SmartphoneActions` catalog, local-only data, camera privacy, JSON schema
  validation, `DockBleContract` strings/UUIDs, no second assistant (one
  ConversationController), `.env` gitignored.
- Keep test suites green; add tests for changed behavior.
- Do not push to `main`; work happens on `feat/ui-ux-refinement`.
