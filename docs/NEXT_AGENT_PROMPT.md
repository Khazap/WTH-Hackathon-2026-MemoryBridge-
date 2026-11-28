# Prompt for the next AI coding agent

Copy everything below this line into your agent's first message.

---

You are the frontend/UX agent for **MemoryKaki** (MemoryBridge), a voice-first Android
companion app for elderly users. The full integration baseline is already on branch
**`feat/ui-ux-refinement`** — check it out, work only there, never push to `main`.

**Onboarding, in order:**
1. Read `docs/AI_DEVELOPMENT_CONTEXT.md` — complete product/architecture context.
2. Read `docs/UI_UX_HANDOFF.md` — what you own, what exists, what you must not break.
3. Read `docs/UX_ISSUES_AND_PRIORITIES.md` — the prioritised problem list from real
   user testing.
4. Inspect the actual source (`app/src/main/java/com/example/memorybridge/`) and the
   current screenshots in `docs/screenshots/` to confirm each problem before fixing.
5. Run the app: `.\gradlew.bat assembleDebug`, install
   `app\build\outputs\apk\debug\app-debug.apk` on the `Medium_Phone_API_37.0` emulator
   (lock-screen PIN 1234; the emulator has no real audio, so STT needs a physical
   device for full validation).

**Your mission, in priority order:**
1. **P0 fixes first** (`docs/UX_ISSUES_AND_PRIORITIES.md`): assistant interrupting
   speech; unreliable intent execution; step-by-step spoken guidance; confusing
   Kopitiam start/gesture flow. Investigate the suspected causes in the code before
   changing anything; do not assume.
2. **Improve existing feature experiences** (games, memories, family, reminders,
   smartphone help, caregiver mode) before adding anything new.
3. **Visual redesign**: large readable text, one obvious primary action per screen,
   meaningful visuals over text, consistent feedback patterns, accessibility.

**Rules:**
- Usability over cosmetics — optimise for an elderly user finishing tasks by voice.
- Preserve: the single-assistant architecture (`VoiceHost`/`ConversationController`),
  explicit confirmation before sensitive actions, the curated `SmartphoneActions`
  catalog, local-only data, the confirmed BLE contract in `DockHardware.kt`
  (UUIDs/payloads — see `HARDWARE_DOCK_SPEC.md`), camera privacy, all existing tests
  passing (81 JVM + 5 backend).
- Every changed user flow gets a manual smoke test; every state is reachable and
  recoverable (no dead ends, no disabled retry after errors).
- Run before every commit: `.\gradlew.bat assembleDebug testDebugUnitTest lintDebug`
  — all must pass. Emulator smoke after UI changes; physical-device voice test before
  any demo claim.
- No new dependencies without strong justification; no invented features.
- Commit to `feat/ui-ux-refinement` with clear messages; never force-push.
