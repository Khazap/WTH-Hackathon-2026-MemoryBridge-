# UX Issues and Priorities — MemoryKaki

Problems identified during real user testing by the project lead (2026-11-29), plus
findings confirmed by direct source inspection during the handoff audit. Every entry
states whether it was **observed in testing** or **inferred from source**. The next
agent should treat the P0 list as the first sprint.

Priority legend: **P0** = blocks the core experience; **P1** = significantly degrades
quality; **P2** = polish.

---

## Status update (2026-11-29, early morning)

- **P0-1 (interrupting):** silence windows raised to 2.5 s / 2.0 s (`SpeechTiming` in
  `VoiceConversation.kt`), mic reopen delay 1.2 s; the user can tap "Done talking" (or press the
  dock) to finish early. Needs a physical-device voice test.
- **P0-2 (requests not executing):** fixed. Direct requests ("open my games") navigate right
  after the spoken reply (`ConversationController.autoRoute`); AI-initiated suggestions,
  calls and app opening still confirm. Natural yes/no answers (`ConfirmationWords`), and a
  safety net for replies that announce an action without attaching it (`AnnouncedAction`).
  Verified on the emulator.
- **P0-3 (step-by-step guidance):** done for Kopitiam (native step guide); other activities not yet.
- **P0-4 (Kopitiam):** done — native start, play and result screens (see AI_DEVELOPMENT_CONTEXT §12).
- **P1-1:** Talk screen redesigned — one state-aware primary button, four shortcuts (Games,
  Memories, Family, Phone help), typing behind "Type instead"; mic usable after errors;
  "End chat" no longer a dead end ("Start talking again").

---

## P0-1 — AI assistant interrupts the user's speech (observed in testing)

**Current behaviour.** The recognizer is configured one-shot with aggressive silence
windows; in several observed sessions the assistant cut the user off mid-sentence or
submitted a half-utterance. Relevant code: `VoiceConversation.kt`
(`EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS=1000`,
`EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS=1100`,
`EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS=700`),
`onEndOfSpeech()` path, and the relisten effects in `TalkScreen.kt` /
`ContextAssistant.kt` (`LaunchedEffect(relistenSignal)` with a 700 ms delay).

**Suspects to investigate (in order):**
1. Silence windows too short for elderly speech pace (pauses mid-sentence).
2. `onEndOfSpeech` firing on ambient noise → early `stopListening`.
3. Automatic relisten (touch flow) capturing the tail of TTS output despite the
   700 ms guard (`relistenSignal` in `TalkScreen.kt`, `ContextAssistant.kt`).
4. Hardware vs touchscreen divergence: `hardwareSessionActive` suppresses relisten,
   but the first-press greeting flow opens the mic right after TTS
   (`hwListenSignal`, 400 ms delay) — verify the recognizer cannot hear TTS tail.
5. `VoiceInputController.stop()` (second press) finalizing too early if the user
   pressed to *start* speaking rather than *stop*.

**Expected behaviour.** The user can finish speaking naturally. Silence tolerance
should be tuned for elderly speech (longer windows, possibly 2–3 s), submission waits
for genuine end-of-utterance, and the mic never captures TTS output.

**Preserve.** The two-press hardware recording contract (`START/STOP_RECORDING_REQUEST`
handling in `DockHardware.kt` / `HARDWARE_DOCK_SPEC.md`) must keep working; touching
silence parameters is fine, changing the BLE contract is not.

**Acceptance criteria.** (a) 10 consecutive spoken sentences of 5–15 s each are
transcribed in full, none submitted early; (b) no reported case of the assistant
answering before the user finished; (c) hardware two-press flow unchanged;
(d) `RecordingBusTest` + `DockBleContractTest` still pass.

---

## P0-2 — Assistant does not execute the user's intention reliably (observed in testing)

**Current behaviour.** Verbal requests for activities often produce a spoken
acknowledgement but no navigation; the user must tap through manually. Relevant code:
`ConversationController.kt` (`submit()`, pending-action queue, `respondToPendingAction`),
`IntegrationContracts.kt` (`ConversationalIntentDispatcher` allow-list),
`Inference.kt` (`ProxyInferenceClient`, `StructuredReplyParser`),
`AssistantContext.kt` (QuickReplies intercepts), `backend/prompt.mjs` (intent
vocabulary and mandatory-confirmation rules).

**Suspects to investigate:**
1. LLM returning speech-only replies with no `intent` action (prompt/schema drift) —
   check `StructuredReplyParser` rejection paths and proxy logs.
2. Dispatcher allow-list too narrow for how users actually phrase requests (vocabulary
   gap between `prompt.mjs` and natural speech).
3. Pending action dropped or overwritten by the next turn before confirmation
   resolves (queue handling in `submit()`/`respondToPendingAction`).
4. Confirmation never requested or phrased confusingly, so the action silently
   expires.

**Expected behaviour.** Request → understood intent → correct validated action →
spoken explanation ("Opening Games for you…") → navigation happens automatically;
explicit confirmation is asked in natural language where appropriate and the
confirmed action always executes.

**Preserve.** Confirmation-before-sensitive-action (dialler, app opening); the
allow-list validation itself (extend the vocabulary, don't remove validation).

**Acceptance criteria.** (a) All intents in the test vocabulary navigate on first
spoken request in 9/10 tries; (b) no navigation without confirmation where required;
(c) `IntentDispatcherTest`, `CompanionCoreIntentTest` extended to cover new phrasings.

---

## P0-3 — Guidance behaves like a chatbot, not a step-by-step guide (observed in testing)

**Current behaviour.** The contextual assistant sheet lists suggestions and speaks
summaries but the user must still figure out screens alone. Relevant code:
`AssistantContext.kt` (AppScreenContext, suggestion chips), `ContextAssistant.kt`
(sheet, chips, mic), per-activity progress state in the game screens
(`GamesScreen.kt`, `TreeScreens.kt`, `KopitiamScreen.kt`).

**Expected behaviour.** One instruction at a time, spoken aloud, with the relevant
control visually highlighted; the guide waits for the user's real interaction (not a
timer), then advances when the step completes; instructions repeatable on request
("what did you say?"); activity progress is preserved throughout.

**Implementation direction.** The sheet's `AssistantContext` already tracks screen +
progress. Add a step-model per screen (ordered steps, current index, completion
detection hooking the existing progress callbacks in each activity screen), speak the
current step via `SpeechOutput`, highlight the target composable (existing pulse
mechanism), and keep the sheet open across steps. The camera game has step events
already (`REMEMBER · PREPARE · SERVE` phases) that can drive steps.

**Acceptance criteria.** (a) On every activity screen, opening help speaks the next
single action; (b) completing it advances the guide; (c) "repeat" re-speaks; (d)
progress counters unchanged after using help.

---

## P0-4 — Kopitiam experience is confusing (observed in testing)

**Current behaviour.** The game loads the standalone prototype's UI inside the
WebView (`app/src/main/assets/kopitiam/index.html`): users don't know how to begin,
which gestures to perform, or what happens next. Camera permission is requested
in-context; MediaPipe two-hand tracking with GPU→CPU fallback works; touch fallback
works; completion bridges back via `MemoryKakiAndroid.onGameComplete` (validated in
`KopitiamBridgeTest`).

**Expected behaviour.** The game is presented as part of MemoryKaki: clear start
moment, gesture instruction with visual demo, calibration hint, live feedback during
recognition, progress indication (orders remaining), forgiving error recovery, and a
celebration on completion that returns to the assistant.

**Constraints.** Preserve MediaPipe gesture recognition and the original activity
mechanics (orders, gestures, scoring 0–4); the JS bridge and its validation must stay
intact. Do not blindly copy more of the standalone prototype's chrome. Changes may
target the surrounding native UI (`KopitiamScreen.kt`) and the page's presentation
layer, keeping `index.html` mechanics untouched where possible.

**Acceptance criteria.** (a) A first-time user starts the camera and completes one
order without external help; (b) gesture instructions are spoken + shown; (c) touch
fallback still fully playable; (d) `KopitiamBridgeTest` passes unchanged.

---

## P1-1 — Overall elderly usability (observed in testing)

Individual findings, all in the elderly-facing composables (`MainActivity.kt` Home,
`TalkScreen.kt`, `GamesScreen.kt`, `TreeScreens.kt`):

1. **Mic button disabled after a recognition error** (inferred from source,
   `TalkScreen.kt`: `enabled = companionState == IDLE` while `CompanionState.ERROR`
   persists) — the on-screen error says "try again" but the button can be greyed out;
   retry by voice is blocked until state manually resets. Fix: enable the mic in
   ERROR state too (the error path already handles permission cases), or reset to
   IDLE after the spoken error.
2. Competing controls: "Start talking", "■ Stop", "End conversation", chips and text
   field appear simultaneously; the primary action isn't visually dominant.
3. Text-heavy screens (memory tree, caregiver lists) — read aloud instead of show.
4. Unclear navigation between Home/Talk/More/Caregiver for first-time users.
5. Missing contextual feedback after voice actions (was that heard? did it work?).
6. Inconsistent interaction patterns between the assistant sheet and the Talk screen.

**Acceptance criteria.** One obvious primary action per screen; every list screen has
a read-aloud path; all controls reachable at 48dp+; state feedback always visible.

---

## P1-2 — Improve existing features (inferred from source / partial observation)

- **Family** (`TreeScreens.kt`, `SmartphoneActions.kt`): dialler flow works but
  relationship labels and ambiguity resolution ("which daughter?") are text-only;
  make confirmation spoken with names read aloud.
- **Memories** (`TreeScreens.kt`): tree navigation is deep; add spoken "read this
  story" as a first-class action on every node.
- **Cognitive games** (`GamesScreen.kt`): several games remain functional prototypes
  awaiting visual pass (noted in DEVELOPMENT_PROGRESS.md); unify feedback patterns
  (same completion cue, same retry flow).
- **Reminders**: present list only; add spoken reminder readout and completion
  confirmation.
- **Smartphone assistance** (`SmartphoneActions.kt`): works via voice confirmation;
  surface what will happen before launching ("I will open WhatsApp now") more
  consistently.
- **Caregiver mode** (`CaregiverScreen.kt`): dense forms on phone; group by task,
  add progress feedback after saves.

---

## P2 — Polish

- Dark theme unsupported (by design; keep).
- Sound design: single system tone for completion; a considered sound set is future
  work.
- Animations/transitions are Material defaults; no custom choreography yet.

---

## Cross-cutting acceptance gate

After any change: `.\gradlew.bat assembleDebug testDebugUnitTest lintDebug` passes
(81/81 today), manual smoke of the changed flow on `Medium_Phone_API_37.0` emulator,
and — for anything in the voice path — a physical-device spoken test before demo.
