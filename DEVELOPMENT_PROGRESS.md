# MemoryKaki / MemoryBridge+ Development Progress

Last verified: 2026-11-28 (Asia/Singapore)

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
