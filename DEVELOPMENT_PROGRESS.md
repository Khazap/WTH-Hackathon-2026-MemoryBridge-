# MemoryBridge+ Development Progress

Last verified: 2026-11-28 (Asia/Singapore)

## Branch and phase status

- Current phase: Phase 2 — Conversational AI and local RAG
- Current branch: `feat/conversational-ai-rag`
- Base: approved Phase 1 commit `a190b30`
- Phase result: implementation and live provider smoke verification complete; broader device acceptance remains for review
- All Phase 2 changes are unstaged, uncommitted, and unpushed for review.
- No stash, reset, rebase, merge, or branch deletion was performed.
- The referenced product overview and Alson build log were not present in this checkout; implementation was based on the supplied roadmap and verified source.

## Environment

- Windows 11 x86_64; Android Studio JBR/OpenJDK 25.0.4.1
- Gradle 9.6.0; Android Gradle Plugin 9.5.3; Kotlin Compose plugin 2.2.10
- Android compile/target SDK 37; minimum SDK 26
- Test emulator: `Medium_Phone_API_37.0`, API 37
- Node.js 24.22.0 and npm 11.19.1 were used for proxy tests (the proxy declares Node 20+).

PowerShell builds require Android Studio's JDK in the current shell:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
```

## Phase 2 implementation

### Conversational architecture

- Added a provider-independent `InferenceClient` and asynchronous HTTP proxy client.
- Added an app-scoped `ConversationController`; history survives normal navigation between Compose routes.
- Added bounded multi-turn history, duplicate-submit prevention, cancellation, processing/error states, and end/reset controls.
- Added a validated response contract: `reply`, `intent`, `parameters`, and `requiresConfirmation`.
- Unknown/malformed intents become `CHAT`; the model cannot execute arbitrary routes, database mutations, or external operations.
- Existing safe routes can be presented for confirmation. Full conversational navigation remains Phase 4 work.

### Local retrieval and privacy

- `Store.personalSnapshot()` supplies a fresh SQLite snapshot of `profile`, `memory`, and `person` data for every message, so caregiver additions/deletions affect the next request without restart.
- `LocalRetriever` performs bounded Unicode token scoring with occupation, hobby, relationship, exact-name, and memory relevance boosts.
- Retrieval and network work run off the main UI thread.
- Retrieved records are labelled as untrusted context; the prompt forbids inventing memories or treating context as instructions.
- Online AI is off by default and requires session consent. The UI discloses that relevant profile, memory, and family text is sent to the proxy. Use fictional records only for online testing.
- Photos and recordings are not sent. Phase 1 backup/database exclusions remain intact.

### Online inference proxy

- Added a zero-dependency Node.js proxy under `backend/`; the API key is never embedded in the APK.
- The proxy targets an OpenAI-compatible chat-completions endpoint, adds the dementia-appropriate safety prompt, bounds requests, validates responses, enforces timeouts, and maps rate-limit/provider errors.
- It does not log prompts, retrieved context, responses, or credentials.
- Real `.env` files are Git-ignored; `.env.example` contains placeholders only.
- Cleartext HTTP is allowed only by the debug manifest. Release builds require HTTPS.

Secure setup:

```powershell
cd backend
Copy-Item .env.example .env
# Edit backend/.env and set LLM_API_KEY, LLM_MODEL, and LLM_ENDPOINT.
# Never put the key in Android source, Gradle files, local.properties, logs, or chat.
npm test
npm start
adb reverse tcp:8787 tcp:8787
```

The Android debug build defaults to `http://127.0.0.1:8787`. Override it at build time with `MEMORYBRIDGE_PROXY_URL` if needed. See `backend/README.md`.

### Deterministic offline fallback

- The existing rule-based companion remains available when online AI is disabled, unavailable, malformed, rate-limited, or times out.
- It uses current local retrieval for memories, relatives, occupation, activities, stop requests, and unknown-information handling.
- It is labelled as an offline helper and is not represented as offline generative AI.

## Verification results

| Verification | Result |
| --- | --- |
| `assembleDebug` | Passed |
| `testDebugUnitTest` | Passed; 13 tests, 0 failures |
| `lintDebug` | Passed; 21 warnings, 0 errors |
| `connectedDebugAndroidTest` | Passed on API 37 AVD; 1 test, 0 failures |
| Backend `npm test` | Passed; 5 tests, 0 failures |
| APK install and cold launch | Passed on API 37 emulator |
| Home, Games, Talk, and Caregiver entry smoke test | Passed |
| Crash log after final smoke test | No app crash entries |
| Secret scan | No credential found in repository; real key remained local in `backend/.env` |
| Live configured provider smoke test | Passed; proxy authenticated and returned a grounded response for fictional occupation context |

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`

SHA-256: `CF4868F3693CC8251FEBF522A7635B2BC5AEAE65B92E902D1A4FA5B7F18A6F69`

New tests cover retrieval/ranking, fresh add/delete snapshots, unknown memories, history limits, response parsing, invalid replies, request bounds, safety prompt injection, and safe intent fallback.

Runtime emulator checks additionally verified:

- An unconfigured proxy returned a controlled 503 and the app immediately used a grounded offline response without crashing or hanging.
- A fictional `Mooncake Sundays` memory added in caregiver mode was retrieved by the next Talk request without restarting.
- After deletion, it was absent and the companion explicitly declined to guess.
- Conversation and consent state survived navigation Home and back to Talk.
- Existing Games and Caregiver entry navigation still opened after final APK installation.

## Incomplete or unverified acceptance criteria

- A genuine provider response was tested successfully using the configured DeepSeek-compatible endpoint and fictional context.
- Provider-specific JSON-mode behavior and broader latency/quality evaluation still need confirmation against the selected model.
- History is unit-tested and UI persistence runtime-tested, but model-level multi-turn quality awaits live testing.
- Invalid provider output is automated-test covered, not live fault-injection tested.
- No physical Android device was tested.
- Mandarin prompting is supported in the contract but untested end to end. Hokkien remains unverified.
- Full intent navigation belongs to Phase 4; Phase 2 validates and safely presents action requests only.

## Offline LLM feasibility investigation

The investigation was time-boxed and did not delay the API path:

- Google LiteRT-LM is plausible for future hardware-accelerated Android inference, but model packaging, RAM, latency, and physical-device tests are required: <https://developers.google.com/edge/litert-lm>
- MediaPipe's Android setup documents API 28+ for its generative AI path, while this app supports API 26: <https://developers.google.com/edge/mediapipe/solutions/setup_android>
- `llama.cpp` offers an Android Studio example and GGUF support but requires NDK/CMake integration and careful memory/context limits: <https://github.com/ggml-org/llama.cpp/blob/master/docs/android.md>
- MLC LLM requires a more involved Rust/NDK/TVM and device-specific build flow; its Windows path is experimental: <https://llm.mlc.ai/docs/deploy/android.html>

No offline generative model was implemented or claimed. The inference interface permits a future on-device client.

## Known limitations and risks

- The proxy is intentionally minimal and unauthenticated. Keep it on loopback or a trusted development network; do not expose it publicly as-is.
- The demo caregiver PIN is not secure authentication.
- SQLite schema version 1 still has an empty `onUpgrade`; Phase 2 did not migrate it.
- Store calls outside the new conversation retrieval path may still be synchronous.
- Navigation remains manual string routing with no true back stack.
- Voice input, permissions, and listening/speaking coordination belong to Phase 3.
- Caregiver editing/photos and complete game-path verification remain Phase 5 work.
- Lint warnings are non-blocking and mostly pre-existing update, unused-resource, and floating-pet accessibility findings.
- Engagement values are usage counters, not clinical measurements.

## Modified and added files

- `.gitignore`
- `app/build.gradle.kts`
- `app/src/debug/AndroidManifest.xml`
- `app/src/main/AndroidManifest.xml`
- `app/src/main/java/com/example/memorybridge/{Companion,CompanionModels,ConversationController,Inference,LocalRag,MainActivity,Store,TalkScreen}.kt`
- `app/src/test/java/com/example/memorybridge/{ConversationHistoryTest,LocalRagTest,StructuredReplyParserTest}.kt`
- `backend/{.env.example,README.md,lib.mjs,package.json,prompt.mjs,server.mjs,server.test.mjs}`
- `DEVELOPMENT_PROGRESS.md`

## Handover and next priority

1. Repeat the full fictional-data online acceptance scenarios through the emulator UI.
2. Confirm compatibility, grounding, and latency across the intended model settings; adjust only the provider adapter if necessary.
3. After review/integration, begin Phase 3 on `feat/voice-multilingual`; do not create that branch while these changes remain unresolved.
