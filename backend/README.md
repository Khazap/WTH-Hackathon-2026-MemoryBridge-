# MemoryBridge+ LLM proxy

This zero-dependency Node.js proxy keeps the provider API key out of the Android APK. It accepts bounded context from the app, adds the MemoryBridge+ safety prompt, calls an OpenAI-compatible chat-completions endpoint, validates the structured response, and returns only the normalized contract.

## Configure securely

1. Install Node.js 20 or newer.
2. Copy `.env.example` to `.env` inside this directory.
3. Set `LLM_API_KEY`, `LLM_MODEL`, and `LLM_ENDPOINT` in `.env`.
4. Never paste the key into Android source, `local.properties`, Gradle files, logs, screenshots, or chat.

The real `.env` is ignored by Git. Confirm with `git status --ignored backend/.env` before sharing the repository.

## Run

```powershell
cd backend
npm test
npm start
```

Check the proxy without sending personal data:

```powershell
Invoke-RestMethod http://127.0.0.1:8787/health
```

The Android debug build defaults to `http://127.0.0.1:8787`. Before emulator testing, forward that port to the host proxy:

```powershell
adb reverse tcp:8787 tcp:8787
```

To use another proxy URL:

```powershell
$env:MEMORYBRIDGE_PROXY_URL = 'https://your-proxy.example'
..\gradlew.bat assembleDebug
```

Release builds do not permit cleartext HTTP. A physical-device test over a local network requires deliberate network configuration; do not expose this unauthenticated hackathon proxy to the public internet.

## Privacy behavior

- Online AI is off by default in the app.
- The user must explicitly enable it for the current app session.
- The UI states that relevant profile, memory, and family text will be sent to the configured proxy.
- Only fictional demonstration records should be used for online testing.
- The proxy does not log prompts, retrieved context, provider responses, or the API key.
- Turning online AI off leaves the deterministic local fallback available.

## Provider compatibility

The current adapter targets OpenAI-compatible chat-completions request/response JSON. Configure native-provider adapters only after the provider, model, and endpoint are confirmed. `LLM_JSON_MODE=true` adds `response_format: {"type":"json_object"}` for models that support it.
