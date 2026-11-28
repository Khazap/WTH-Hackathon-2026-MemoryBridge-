# MemoryBridge+ Development Progress

Last verified: 2026-11-28 (Asia/Singapore)

## Branch and phase status

- Current phase: Phase 1 — Project foundation
- Current branch: `chore/project-foundation`
- Phase result: implementation and verification complete; awaiting review
- Changes are intentionally uncommitted, unstaged, and unpushed.
- The pre-existing untracked `.idea/` directory has not been modified or removed by this phase.
- Only the one-line repository `README.md` was available. The referenced Final Product Overview and Alson's Build Log were not present in the checkout.

## Verified environment

- Host: Windows 11, x86_64
- Android Studio bundled JDK: OpenJDK 25.0.4.1
- Gradle wrapper: 9.6.0
- Android Gradle Plugin: 9.5.3
- Kotlin Compose plugin: 2.2.10
- Java source/target compatibility: 11
- Android SDK platform: `android-37.0`
- Android build tools: 36.0.0
- ADB: 37.0.3
- Test AVD: `Medium_Phone_API_37.0`, Android API 37
- Minimum SDK: 26; target/compile SDK: 37

The host shell does not define `JAVA_HOME` and does not expose `java` on `PATH`. Builds work with Android Studio's existing JDK by setting these values for the current PowerShell session:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
```

No JDK, SDK, dependency, or framework was installed during Phase 1.

## Current architecture and data flow

- One Android application module using Kotlin and Jetpack Compose.
- `MainActivity` owns a manual string-route screen state. There is no Navigation component or back stack.
- A single `Store` instance is created at the Compose root. Screens call it directly and synchronously.
- `Store` is a version-1 `SQLiteOpenHelper` database with:
  - `profile(k, v)` for profile values, the demo PIN, activity counters, and appreciation flags.
  - `memory(id, category, title, story)` for memories and approved stories.
  - `person(id, name, relation, note)` for family records.
- First launch seeds the fictional Mr Tan demonstration profile.
- The companion is deterministic and rule-based. It performs live keyword matching against SQLite memories and family records; it is not a generative model.
- Talk messages and navigation state exist only in Compose memory. TTS uses Android `TextToSpeech`.
- The floating pet is a foreground overlay service that launches `MainActivity` with the `talk` route.

## Verified baseline functionality

Verified on the API 37 emulator through Android UI hierarchy inspection and input events:

- Cold start and Home screen.
- Android Back returning to Home.
- Talk screen greeting, built-in suggestion prompt, rule-based reply, and engagement count.
- Games menu showing all ten activities.
- Hawker Centre initial instructions, order selection, correct-answer feedback, and replay control.
- Life Memory Tree category expansion and saved-memory detail display.
- Family Tree, family-member details, linked memory, and family-to-Phone-Help navigation.
- Phone Help task selection and Next-step navigation.
- Caregiver PIN entry with the documented demo PIN.
- Caregiver Profile, Memories, Family, and Activity tabs.
- Activity counters reflected the Talk, Hawker, and memory interactions performed during testing.

These observations establish a smoke-test baseline only. They do not verify every answer path, every game, accessibility behavior, audio quality, or long-term persistence.

## Phase 1 changes

Personal SQLite records are now excluded from Android backup and transfer paths:

- `android:allowBackup` is set to `false`.
- Legacy Auto Backup rules exclude the complete `database` domain.
- Android 12+ cloud-backup rules exclude the complete `database` domain.
- Android 12+ device-transfer rules exclude the complete `database` domain.

The packaged manifest was inspected and contains `android:allowBackup="false"`. Runtime package flags do not contain `ALLOW_BACKUP`.

No feature architecture, dependencies, database schema, or application behavior was otherwise changed.

## Testing results

| Verification | Result |
| --- | --- |
| Unmodified `assembleDebug` baseline | Passed; 36 tasks, 1m14s |
| Modified `assembleDebug` | Passed |
| `testDebugUnitTest` | Passed; 1 test, 0 failures/errors/skips |
| `lintDebug` | Passed; 19 non-blocking findings |
| `connectedDebugAndroidTest` | Passed on API 37 AVD; 1 test, 0 failures/errors/skips |
| Debug APK installation | Passed |
| Final cold start | Passed in 3.55s |
| Post-start fatal exception/ANR check | No matching app crash or ANR entries |
| Runtime `ALLOW_BACKUP` flag check | Flag absent |

Debug APK:

- Path: `app/build/outputs/apk/debug/app-debug.apk`
- SHA-256: `D862D11F17F9586475A4387B90D22DAA515953FB7FE2A680AB19B66A3C61F1A6`

Lint completed without blocking the build. Findings include dependency update notices, unused template colors, one obsolete Lifecycle lint registry warning, a `String.toUri` suggestion, and two floating-pet touch accessibility warnings. Dependency upgrades were deferred to avoid unnecessary Phase 1 risk.

## Known limitations and risks

- No LLM, modular inference interface, conversation history model, or offline generation exists yet.
- No speech recognition, microphone permission flow, shared companion state machine, or stop-speaking control exists.
- Mandarin is limited to selected labels and TTS locale selection. Companion responses remain English. Hokkien is unsupported.
- Conversation state is lost after navigating away from Talk.
- Navigation uses unvalidated string routes and Android Back always returns to Home.
- Caregiver mode can add/delete memories and people but cannot edit existing records or attach photographs.
- The PIN is a visible demo gate, not secure authentication.
- SQLite access runs synchronously on the UI thread; database version 1 has an empty `onUpgrade` implementation.
- Engagement values count openings/messages, not clinical outcomes or verified activity completion.
- Phone Help is static instruction only; no Accessibility Service is implemented.
- The floating pet constantly moves, has no quiet hours/schedule, and has accessibility lint warnings. Overlay behavior and permission flow were not tested in this phase.
- TTS controls rendered, but audible speech and language availability were not verified.
- Only Hawker Centre received an interaction-path smoke test. The other nine activities were confirmed present in navigation but not fully exercised.
- No physical Android device was tested.
- Existing automated tests are Android template tests and do not provide meaningful feature coverage.
- There is no formal companion activation/state contract for hardware and no computer-vision event interface. Touch reminiscence remains available.

## Remaining roadmap

1. Phase 2 — Add the modular conversational inference layer, grounded local retrieval, context limits, safety prompt, deterministic fallback, and acceptance tests.
2. Phase 3 — Add speech recognition, conversation states, TTS coordination, permissions, and English-first voice interaction.
3. Phase 4 — Add validated structured intents and conversational navigation while preserving conversation context.
4. Phase 5 — Complete caregiver editing/photos/story workflows and systematically test all ten activities.
5. Phase 6 — Make the pet predictable, configurable, opt-in, and compatible with Android background restrictions.
6. Phase 7 — Implement and test one consent-based Accessibility Service phone-assistance workflow.
7. Phase 8 — Document and expose stable companion, hardware-state, and computer-vision integration contracts.
8. Phase 9 — Run the full end-to-end workflow, failure cases, persistence checks, lint, tests, emulator tests, and physical-device tests where available.

## Technical decisions and handover requirements

- Retain `SQLiteOpenHelper` and the existing Compose structure for the MVP.
- Keep all personal records local and keep backup disabled/excluded unless a later privacy review explicitly changes the policy.
- Do not treat keyword retrieval or cached responses as generative AI.
- Preserve deterministic companion behavior as the fallback when Phase 2 adds an inference provider.
- Phase 2 must start only after these uncommitted Phase 1 changes are reviewed and an appropriate prerequisite branch state is approved.
- Before Phase 2, obtain the missing product overview/build log if their exact contents are required for acceptance decisions.
