# UI/UX Handoff — for the frontend teammate

You now own the **user experience of MemoryKaki**: visual design, user flows, feature
interaction logic, AI assistant presentation, contextual guidance, navigation,
activity instructions, visual feedback, animations, accessibility — for both the
elderly-facing and caregiver-facing screens. This is not just a styling pass: you are
expected to change user-facing logic where usability requires it.

**Start with `docs/UX_ISSUES_AND_PRIORITIES.md`** — the P0 list is your first sprint.
Read `docs/AI_DEVELOPMENT_CONTEXT.md` for how the app works. Read
`docs/NEXT_AGENT_PROMPT.md` for the working prompt for your AI agent. Screenshots of
the current build are in `docs/screenshots/`.

Your branch: **`feat/ui-ux-refinement`** (already pushed, contains the full
integration baseline — everything the team built). Commit there. Never push to
`main`.

## What exists, how it's implemented, and what's wrong with it

### 1. Conversation (Talk) — the heart of the app
- **Files:** `TalkScreen.kt`, `ConversationController.kt`, `VoiceConversation.kt`,
  `ContextAssistant.kt`, `AssistantContext.kt`
- **Now:** voice-first screen: otter, greeting, big mic/stop, suggestions, subtitles,
  text fallback. One shared conversation controller; pet and BLE dock button route
  into the same controller via `VoiceHost`.
- **Problems:** assistant interrupts speech (P0-1), unreliable intent execution
  (P0-2), chatbot-like guidance (P0-3), mic button can be disabled after an error
  (P1-1), too many controls competing on screen.
- **Intended experience:** the user speaks naturally, is understood, is told clearly
  what will happen, and it happens.

### 2. Contextual assistant sheet
- **Files:** `ContextAssistant.kt`, `AssistantContext.kt`
- **Now:** bottom sheet over any screen with screen-aware chips, spoken guidance,
  QuickReplies for self-contained requests; keeps activity progress intact.
- **Problems:** generic guidance; doesn't step the user through screens (P0-3).
- **Intended:** one spoken instruction at a time, highlights the action, waits for
  real interaction, advances on completion, repeatable.

### 3. Games & activities
- **Files:** `GamesScreen.kt`, `KopitiamScreen.kt`, `app/src/main/assets/kopitiam/index.html`
- **Now:** games hub with 11 activities; Kopitiam is the camera/gesture game inside a
  WebView (original teammate prototype packaging), Hawker Centre and kopi have richer
  visuals, others are functional prototypes.
- **Problems:** Kopitiam is confusing to start/perform gestures (P0-4); inconsistent
  feedback across games (P1-2).
- **Constraints:** preserve MediaPipe gesture recognition, the `MemoryKakiAndroid`
  JS bridge + its validation, order/gesture mechanics. The standalone prototype's
  interface should not be copied further; integrate visually into MemoryKaki.

### 4. Memories, family, stories
- **Files:** `TreeScreens.kt`, `Store.kt`
- **Now:** life-memory tree, family records with photos and dialler, saved stories,
  caregiver editing.
- **Problems:** deep navigation, text-heavy, no read-aloud of story nodes (P1-2).

### 5. Reminders & smartphone help
- **Files:** `MainActivity.kt` (Reminders route), `SmartphoneActions.kt`
- **Now:** caregiver-managed reminders list; curated CALL_PERSON/OPEN_APP with
  confirmation.
- **Problems:** list-only presentation; confirmation quality varies (P1-2).

### 6. Caregiver mode
- **Files:** `CaregiverScreen.kt`
- **Now:** PIN gate (demo PIN 1234), tabs (Profile/Family/Reminders/Activity),
  hardware dock enable/disable, AI consent, language.
- **Problems:** dense forms; save feedback weak (P1-2).

### 7. Hardware dock
- **Files:** `DockHardware.kt`, `HARDWARE_DOCK_SPEC.md`
- **Now:** BLE dock (ESP32 + physical button + blue LED) starts/stops the assistant;
  two-press recording flow; LED mirrors real mic activity.
- **Constraint:** the BLE contract (UUIDs, payload strings) is confirmed with the
  hardware teammate — do **not** change it. The two-press interaction (press to
  record, press to submit, greeting on first press) is the agreed UX; refine the
  on-screen presentation, not the contract.

### 8. Proactive companion (pet)
- **Files:** `PetService.kt`, `ProactiveCompanion.kt`
- **Now:** stationary otter overlay with short invitation bubbles, quiet hours; tap
  routes to Talk.
- **Problems:** invitation text can overlap content on small screens (P1-1).

## What you must not break

1. The single-assistant architecture (one `ConversationController`,
   `VoiceHost` registry — no second assistant, ever).
2. Explicit confirmation before dialler/app-opening/story-save.
3. `SmartphoneActions` curated catalog + validation.
4. `DockBleContract` UUIDs/payloads; `RecordingBus` semantics (LED mirrors real mic).
5. Local-only data (SQLite), camera privacy (video never leaves the WebView),
   `.env` gitignored, no credentials in the repo (it's public).
6. Test suites: 81 JVM tests + 5 backend tests must stay green.

## Verification gate (run before every commit)

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug
```

Emulator smoke target: `Medium_Phone_API_37.0` (lock-screen PIN is 1234). Install
`app\build\outputs\apk\debug\app-debug.apk`, force-stop before reinstall. Voice
changes need a physical-device test before any demo claim.
