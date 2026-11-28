# MemoryKaki / MemoryBridge+ Development Progress

Last verified: 2026-11-29 (Asia/Singapore)

## P0 AI experience correction

- The launcher now opens directly into MemoryKaki. The former elderly feature dashboard is no longer the primary route; manual Games, Memories, Family, and Phone Help remain under a discreet `More` fallback.
- Replaced the long scrolling Talk form with a fixed voice-first layout: prominent otter, personalised greeting, state guidance, large microphone/stop controls, readable subtitle history, text fallback, confirmation controls, caregiver access, and end-chat action.
- Removed backend/proxy/source/internal-state labels from the normal elderly interface. Online-AI consent and its data disclosure now live in caregiver Profile settings and are enabled by default for the fictional demo unless a caregiver disables them.
- Corrected TTS routing from accessibility volume to navigation-guidance speech audio, added transient audio focus, selected the best installed non-network locale voice, retained a clear 0.88x rate, and abandoned focus on completion/error/stop. Per-utterance volume is normalised without changing device volume.
- Speech recognition no longer cancels and immediately restarts the recognizer. It uses explicit silence windows, guards duplicate starts, and produces controlled permission/network/no-match fallbacks.
- Added explicitly activated continuous voice sessions: after TTS completion, MemoryKaki waits 700 ms and resumes one-shot listening. Stop/end disables relistening, cancels recognition/processing/speech, and prevents TTS feedback capture.
- Confirmed the real configured LLM path at runtime: the local proxy logged a completed provider request for `I'm bored`; MemoryKaki returned a natural activity suggestion, requested confirmation, opened Games after acceptance, and returned to the same retained conversation.
- Family intents can now carry a validated `personName` parameter and open the matching saved family profile directly. Offline relation matching also resolves requests such as `my granddaughter` from local records.
- Added an explicit ordinary-conversation fallback for `I just want to talk`, avoiding unnecessary activity suggestions.
- Replaced the floating cat with the same otter asset. The overlay is stationary; invitation text uses a short-lived teal bubble above the otter rather than a persistent overlapping yellow box.

### P0 verification

- API 37 emulator: launcher opened directly to the companion; large microphone was above the fold; no dashboard or developer status text was present.
- Speech recognizer entered listening; the emulator's lack of audio produced a controlled on-screen error. Real transcription accuracy remains a physical-device requirement.
- Configured provider request completed and returned an online response; activity confirmation, route execution, Back return, and history retention were runtime-verified.
- `assembleDebug`, 24 JVM unit tests, `lintDebug`, 3 connected emulator tests, and 5 backend tests passed. Lint has no errors.

### Remaining physical-device checks

- Subjective TTS loudness, clarity, selected installed voice, microphone accuracy, and continuous spoken multi-turn timing cannot be established from the silent emulator. The audio routing/focus lifecycle is corrected, but a physical-device listening test is still required before calling the volume issue fully verified.
- The emulator could verify listening state and provider execution only; it could not supply natural microphone audio for a complete spoken round trip.

## Elderly experience refinement (in progress on `feat/elderly-experience-refinement`)

- Branch was created with the prior Phases 3–6 working changes intentionally carried forward unstaged, at user direction. Nothing has been staged, committed, merged, or pushed.
- Added a locally bundled, generated MemoryKaki otter companion illustration (`res/drawable-nodpi/memorykaki_otter.png`) and a small shared elderly-facing visual system: warm cream panels, high-contrast teal emphasis, and a subtle companion state pulse.
- Refined the Talk surface into a clearer voice-first companion experience: character, readable current-state explanation, large existing Speak/Stop controls, subtitles, and conversation continuity remain intact.
- Added a warm companion introduction panel to Home while preserving existing manual navigation as a fallback.
- Refined the Hawker Centre opening with a recognisable named hawker-stall scene card and familiar-food context, while retaining the existing order, hint, replay, and supportive feedback mechanics.
- Refined touch reminiscence with contextual kopitiam/kitchen/garden panels. Kopi now shows a pot/cup visual fill treatment; all touch/skip behavior and Raphael's independent gesture contract remain unchanged. A quiet completion cue is intentionally separate from spoken TTS.

## Phase 7 — contextual smartphone assistance (committed)

- Store schema v3 (non-destructive migration): `person.phone`, caregiver-managed `reminder` table (routines, reminders, appointments), and `activity_event` table for completion history.
- Curated, validated smartphone action system (`SmartphoneActions.kt`): `CALL_PERSON` and `OPEN_APP` only. Phone numbers and names always come from saved records; the assistant never invents contacts or numbers.
- `CALL_PERSON` opens the Android dialler with the saved number pre-filled; the elderly user always presses the call button themselves. Confirmation (touch or voice) is required before the dialler opens.
- `OPEN_APP` launches only catalogued well-known apps (WhatsApp, YouTube, camera, photos, clock, calculator, calendar, browser), with a final availability check against the installed package manager at execution time. Nothing uncatalogued can ever be launched.
- Ambiguous family requests ("call my daughter" with multiple daughters) ask a spoken clarification question and resolve on the next reply; the answer is matched only against the saved options.
- Missing data (no saved people, no saved phone number) produce a spoken explanation directing the user to caregiver mode, never a guess.
- Caregiver app: phone numbers in Family, full routine/reminder/appointment editing in a new Reminders tab; elderly My Reminders screen; Home/Talk shortcuts. Family tree person screens open the dialler directly when a number is saved.
- Backend prompt now allows the new intents; offline companion fallback covers them; `VIEW_REMINDERS` routes to the elderly Reminders screen.

### Phase 7 verification

- 37 JVM unit tests pass (`SmartphoneActionTest`, `CompanionCoreIntentTest`, dispatcher tests), including intent-resolution, ambiguity, missing-number and catalogue tests.
- 5 backend tests pass; `node --check` clean.
- `assembleDebug`, `lintDebug`: clean.

## Phase 8 — Kopitiam Memory Shop (V7) integration (committed)

- The teammate's `references/MemoryBridge_Kopitiam_V7.html` is packaged unmodified-mechanically as `app/src/main/assets/kopitiam/index.html`. All original mechanics, two-hand MediaPipe tracking, GPU→CPU delegate fallback, touch fallback, order/gesture logic, `?test=1` interface and camera lifecycle are unchanged. Only asset URLs (local-first), the completion notification, and a native TTS fallback are wired to the app.
- MediaPipe `vision_bundle.mjs`, both wasm variants and `hand_landmarker.task` (~25 MB) are bundled locally in assets; the page tries local assets first over the local origin and only falls back to the CDN paths from the original file when not running inside the app. Camera permission is requested in-context before activation; the game remains fully playable by touch if the camera is denied. Camera video never leaves the WebView; it is never recorded or transmitted.
- The WebView is loaded from a secure local origin (`https://appassets.androidplatform.net`) through a custom asset interceptor: `allowFileAccess` and `allowContentAccess` are disabled; `onPermissionRequest` grants camera/microphone only to the bundled local-origin page.
- Game completions cross a narrow JS bridge (`MemoryKakiAndroid.onGameComplete`) and are strictly validated (activity, status, score 0–4, bounded field lengths, payload size cap) before being recorded as an `activity_event` with id, status, timestamp and actual score. Duplicate completion events are dropped. This is gameplay record-keeping only — never a medical assessment.
- Caregiver Activity tab now shows recent completed Kopitiam orders alongside existing counters.
- Conversational launch: `OPEN_KOPITIAM` intent (backend-prompted and offline fallback), routing to the Kopitiam screen via all standard confirmation paths, plus Games grid and Reminiscence picker entries.
- Hardware (§8.10): no dock firmware/protocol exists yet, so nothing is fabricated. A debug-only adult-mode control simulates the future dock button by invoking the same companion-activation path the real button will use.

### Phase 8 verification

- 51 JVM unit tests pass, including 13 new `KopitiamBridgeTest` cases (payload validation, malformed/oversize rejection, routing, offline launch).
- 5 backend tests pass; `node --check` clean.
- `assembleDebug`, `lintDebug`: clean. APK size 25.5 MB (locally bundled MediaPipe model + wasm).
- Emulator/physical camera round-trip remains to be verified on a real device (see `docs/UI_UX_HANDOFF.md`), including two-hand tracking performance.


### Refinement verification

- `assembleDebug testDebugUnitTest`: passed after refinement edits.
- Final installed debug APK smoke test on API 37 emulator: Home, refined Talk, MemoryKaki avatar/state text, and Speak control rendered; no crash-log entries.
- The generated illustration is locally bundled; no external runtime asset download is used.

### Refinement limitations

- No photorealistic personal imagery is fabricated; only caregiver-selected local photo URIs are shown as personal records.
- Gentle sound currently uses an Android system tone only for activity completion; actual audio mix/volume needs physical-device review.
- The richer activity visuals currently focus on P0 Hawker Centre and kopi; remaining games remain functional prototypes pending a separate visual pass.

## Branch and sprint status

- Current branch: `feat/core-mvp-integration`
- Base: committed Phase 2 implementation `05a4d81`
- Scope: combined Phases 3–6
- Result: core implementation complete and final automated/emulator regression gate passed
- All sprint changes remain unstaged, uncommitted, and unpushed for review.
- No merge, rebase, stash, reset, or changes to `main` were performed.

## Implemented

### Phase 3 — Voice and languages

- Added Android one-shot speech recognition with runtime microphone permission handling.
- Added the pipeline STT → existing local RAG → existing LLM/fallback → automatic TTS.
- Added large Speak/Stop controls, manual text fallback, listening/processing/speaking cancellation, and recognition/connectivity error messages.
- TTS is stopped before listening, preventing microphone feedback. The microphone never starts continuously or in the background.
- Exposed observable `IDLE`, `LISTENING`, `PROCESSING`, `SPEAKING`, and `ERROR` states for future LED integration.
- Caregiver language selection configures STT, AI request language, and TTS. English uses `en-SG`; Mandarin uses `zh-SG` where platform services support it.
- Hokkien remains explicitly unsupported/unverified; no large speech model was added.

### Phase 4 — Conversational navigation

- Added a strict allow-listed intent dispatcher for Games, Hawker Centre, Movement Memories, Family, Life Memories, Phone Help, storytelling, recommendations, return, and stop.
- Added spoken and touch yes/no confirmation, refusal/cancellation handling, and duplicate-navigation prevention.
- Suggested activities require confirmation; stories require separate explicit save approval.
- Direct Hawker and Movement Memories routes open the requested activity rather than only the game menu.
- Activities launched from Talk return to Talk on exit with history retained. Existing manual navigation remains available.
- Expanded the backend system prompt with intent guidance and mandatory confirmation rules.

### Phase 5 — Existing feature improvements

- Added non-destructive SQLite schema version 2 migration with nullable local photo URIs for memories and family records.
- Added caregiver editing for existing memories and family records, including photo choose/remove controls.
- Added local photo display to caregiver cards, life-memory details, and family details, with a safe unavailable-photo fallback.
- Profile editing remains connected to fresh RAG snapshots; add/edit/delete changes are available to the next companion request.
- Spoken storytelling uses the existing capture → preview → explicit consent → local save path. Saved stories and appreciation messages remain visible in caregiver/life-memory screens.
- Deterministic personalised recommendations remain the offline fallback and now produce validated activity parameters.
- Engagement counters remain usage counts only, not clinical measurements.

### Phase 6 — Proactive companion

- Replaced constant pet movement/bouncing with a predictable lower-right position.
- Pet invitations use approved local suggestions; tapping the pet uses the shared Talk activation path.
- Added persistent caregiver controls for the pet, scheduled invitations, greeting hour, and quiet hours.
- Added opt-in daily inexact alarms and a notification fallback when the overlay is unavailable.
- Permission denial is handled without bypassing overlay/notification restrictions. The pet never opens the microphone automatically.

## Shared integration contracts

- `CompanionActivation`: shared screen activation for Talk button, pet, scheduled notification, and future hardware. Screen activation and microphone activation are distinct.
- `CompanionState`: observable state contract. Future single-colour LED mapping: idle off; listening/speaking solid; processing blinking; error app-defined.
- `ConversationalIntentDispatcher`: validates model actions against app routes.
- Conversation return mechanism: activity routes launched from Talk return to the retained Talk controller.
- `SensoryReminiscenceContract`: stable Movement Memories route and future gesture identifiers (`kopi_pour`, `stir`, `water`). No computer vision was implemented.

## Verification evidence

| Check | Result |
| --- | --- |
| `assembleDebug` | Passed |
| Android unit tests | 23 passed, 0 failed |
| Connected Android tests | 3 passed, 0 failed on API 37 emulator |
| `lintDebug` | Passed; 21 warnings, 0 errors |
| Backend tests | 5 passed, 0 failed |
| APK install/cold start | Passed |
| App crash log after smoke tests | No crash entries |

Connected tests verify application context, memory/family add-edit-delete persistence across `Store` instances, immediate local retrieval, photo-field persistence/removal, invitation scheduling, and quiet-hour logic.

Emulator runtime checks verified:

- Microphone permission prompt and denied-permission text fallback.
- English recognition entered `LISTENING`; the no-audio emulator returned a controlled recognition error.
- English TTS entered `SPEAKING` and returned to `IDLE` without leaving the microphone active.
- “I miss making kopi” produced confirmation, opened Movement Memories, and returned to Talk with history retained.
- Stationary overlay service started successfully, displayed in a fixed lower-right frame, and tapping it opened Talk.
- Home, Talk, Games, caregiver entry, and application startup remained functional.

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`

SHA-256: `EB0EE6B08710C3D09AE947483F50D0EEFF004C844DC8B538E7F8B957663C2CBC`

## Incomplete or not runtime-verified

- The emulator had no spoken audio input, so real English transcription accuracy and a complete spoken LLM round trip require a physical-device test.
- Mandarin locale routing is implemented but Mandarin STT/TTS availability and quality were not runtime-tested. Hokkien is unsupported/unverified.
- Photo picker UI and local URI handling compile and are migration-tested, but no real gallery photo was selected during this emulator run.
- All ten games compile and remain navigable; only existing targeted paths and Movement Memories navigation were smoke-tested in this sprint. Every correct/incorrect/hint/replay path was not exhaustively rerun.
- Story/appreciation code paths remain connected, but the complete spoken story → caregiver appreciation → elderly readback workflow was not performed end-to-end with real audio.
- Scheduled alarm creation and quiet-hour logic are instrumented-tested; actual next-day delivery, notification-denial UI, OEM background limits, lock-screen behavior, and device reboot rescheduling were not tested.
- No physical Android device was available. No locked-phone activation claim is made.
- The demo caregiver PIN remains a convenience gate, not secure authentication.
- Phase 2's online proxy remains a local hackathon service and must not be publicly exposed without authentication/TLS.

## Files changed in this sprint

- Android configuration: `app/src/main/AndroidManifest.xml`
- Voice/conversation/navigation: `Companion.kt`, `CompanionModels.kt`, `ConversationController.kt`, `IntegrationContracts.kt`, `MainActivity.kt`, `TalkScreen.kt`, `VoiceConversation.kt`, `GamesScreen.kt`
- Caregiver/data/photos: `CaregiverScreen.kt`, `Store.kt`, `LocalPhoto.kt`, `TreeScreens.kt`
- Proactive companion: `PetService.kt`, `ProactiveCompanion.kt`
- AI prompt: `backend/prompt.mjs`
- Tests: `CompanionCoreIntentTest.kt`, `IntentDispatcherTest.kt`, `StoreCrudInstrumentedTest.kt`, `ProactiveCompanionInstrumentedTest.kt`
- Handover: `DEVELOPMENT_PROGRESS.md`

## Next priorities

1. Review and commit this branch under user control.
2. Perform a physical-device spoken English test, then Mandarin capability test.
3. Select real local photos and verify persistence after process/device restart.
4. Run the full story/appreciation workflow and exhaustive ten-game test matrix.
5. Continue to Phase 7 only after this branch is reviewed/integrated.
