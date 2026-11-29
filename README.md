# MemoryBridge 🦦

**MemoryBridge** is a voice-first Android companion app for elderly users living with mild dementia, built with a Singapore heartland flavour. Its AI companion — **MemoryKaki**, a friendly otter — talks with users in English and Mandarin, helps them use their smartphone, plays gentle memory games with them, and keeps family memories and routines close at hand.

> Built for **WTH Hackathon 2026**. This is a prototype: the demo build ships with a fictional persona ("Mr Tan") and synthetic data only. It is a companion tool, **not** a medical or clinical device.

<p align="center">
  <img src="docs/screenshots/01_home.png" width="270" alt="Home screen" />
  <img src="docs/screenshots/02_talk_listening.png" width="270" alt="Talk screen" />
  <img src="docs/screenshots/14_caregiver_tabs.png" width="270" alt="Caregiver mode" />
</p>

---

## ✨ What MemoryKaki can do

### 🎙️ Talk — a voice-first companion
- **Voice is primary, touch is fallback.** One big mic button, large text, and a clear conversational flow: *listen → understand → speak back*.
- Chat about anything, or ask MemoryKaki to open games, call family, set routines, or read reminders.
- Careful by design: sensitive actions always ask for a spoken (or tapped) **yes/no confirmation**, and MemoryKaki never invents memories or impersonates relatives.

### 🎮 Games — no timers, no scores
A hub of 11 activities written to be failure-free and confidence-building:
- **Kopitiam Memory Shop** — a camera-first coffee-shop game. Make kopi and kaya toast using **two-hand gesture tracking** (MediaPipe in a WebView — camera video never leaves the device), with touch fallback. Spoken steps in English, Mandarin, Cantonese, Hokkien and Teochew.
- **Mr Tan's Hawker Stall** — remember a customer's kopi/teh/kaya-toast order and serve it.
- **Match the Pairs, Remember the Order, Spot the Difference, Sums, Word Recall**, plus relaxed remember-and-pick games set in a **Neighbourhood Shop, Home Kitchen and Garden** — each ending with a gentle spoken reminiscence prompt.

### 📖 Memories & 👨‍👩‍👧 Family
- A life-story tree — Childhood, Working life, Family, Hobbies, Stories — with photos.
- Family records with photos and phone numbers; "Call" opens the dialler pre-filled (the user always presses call themselves).
- Storytelling capture with **preview → explicit consent → save**.

### 📞 Phone help & ⏰ Reminders
- Step-by-step **spoken guides** for common phone tasks — "Call a family member", "Send a message" — one large step at a time.
- Caregiver-managed reminders and routines, read out by MemoryKaki.

### 🔒 Caregiver mode
A PIN-gated area (demo PIN `1234`) for family members to:
- edit the profile and language preferences,
- manage memories, family records and reminders,
- view completed-game **activity events** (usage info only — never a clinical measure),
- configure the hardware dock and online-AI consent.

### 🦦 Proactive companion & 📟 Hardware dock
- An opt-in floating otter pet offers gentle invitations to chat — it never opens the microphone by itself.
- An optional **ESP32 BLE dock** (advertises as `MemoryKaki`): a big press-to-talk button with a blue LED (on = recording, blink = error). First press greets and opens the mic; press again to stop and send. See [`HARDWARE_DOCK_SPEC.md`](HARDWARE_DOCK_SPEC.md).

---

## 🧭 More screenshots

| | | |
|---|---|---|
| ![Games hub](docs/screenshots/06_games.png) | ![Kopitiam intro](docs/screenshots/08_kopitiam_intro.png) | ![Kopitiam camera](docs/screenshots/09_kopitiam_camera.png) |
| Games hub (11 activities) | Kopitiam — instructions | Kopitiam — hand-tracking camera |
| ![Memories](docs/screenshots/10_memories.png) | ![Family](docs/screenshots/11_family.png) | ![Reminders](docs/screenshots/12_reminders.png) |
| Life-story memory tree | Family records | Reminders |
| ![Assistant reply](docs/screenshots/04_assistant_reply.png) | ![Talk fallback](docs/screenshots/03_talk_error_fallback.png) | ![PIN gate](docs/screenshots/13_caregiver_pin.png) |
| Readable reply subtitles | Controlled error fallback | Caregiver PIN gate |

All 14 captures: [`docs/screenshots/`](docs/screenshots/)

---

## 🛠️ Tech stack

| Layer | Choice |
|---|---|
| Language | Kotlin 2.2, **Jetpack Compose + Material 3** |
| App | Single-`MainActivity` Compose app, controllers + Compose state (no Room/Retrofit/Firebase — deliberately dependency-light) |
| Storage | On-device **SQLite** (`memorybridge.db`, `SQLiteOpenHelper`) — profile, memories, people, reminders, activity events |
| Voice | Android `SpeechRecognizer` (STT) + `TextToSpeech` (TTS), en-SG / zh-SG |
| AI | **Tuas AI** chat completions (OpenAI-compatible, `deepseek-v4.1-flash`) via a strict structured-JSON reply contract, with a **local keyword-retrieval fallback** when offline or unconfigured |
| Kopitiam game | WebView (`https://appassets.androidplatform.net`) + bundled MediaPipe hand tracking |
| Backend | Zero-dependency **Node.js ≥ 20** proxy that keeps the provider key out of the APK |
| Tests | 81 JVM unit tests + 5 backend tests |

## 🤝 How the AI pipeline works

```
 🎤 SpeechRecognizer (STT)
   → local retrieval — keyword match over saved profile, memories & people
   → LLM (Tuas AI, via key in the app or the backend proxy)
   → structured JSON reply { reply, intent, parameters, requiresConfirmation }
   → intent validation (allow-listed) before any navigation or app action
 → 🔊 TextToSpeech (TTS)
```

- **Local-first:** conversation data and the SQLite store stay on the device.
- **Guardrails:** a safety system prompt forbids invented memories, impersonation and clinical claims; every reply is parsed and validated before use.

---

## 🚀 Getting started

### Build the app
```powershell
# requires Android SDK; minSdk 26, target/compileSdk 37
.\gradlew assembleDebug
# APK: app\build\outputs\apk\debug\app-debug.apk (~25 MB, bundled MediaPipe model)
```

### (Optional) run the backend proxy
Keeps the LLM key off the device. Uses `LLM_API_KEY`, `LLM_MODEL`, `LLM_ENDPOINT` from `backend/.env`:
```powershell
cd backend
npm start            # serves GET /health and POST /v1/chat
adb reverse tcp:8787 tcp:8787   # if testing on an emulator
```
Alternatively, put a `TUAS_API_KEY` in `local.properties` (gitignored). With no key, the app runs with its offline local fallback.(Working in progrss)

### Try it
- Launch the app — it boots with the seeded demo persona **"Mr Tan"**.
- Caregiver mode demo PIN: **1234**.
- Best experienced with voice on a physical device; the emulator has no real microphone audio.

---

## 📁 Project layout

```
app/                  Android app (Kotlin + Compose)
  src/main/assets/kopitiam/   Bundled Kopitiam game (WebView + MediaPipe)
backend/              Node.js key-keeping proxy + tests
docs/                 Screenshots, UX handoff, AI dev context
references/           Original standalone Kopitiam prototype (V7)
HARDWARE_DOCK_SPEC.md ESP32 BLE dock contract
DEVELOPMENT_PROGRESS.md  Phase-by-phase dev log
```

## 📄 Docs

- [`DEVELOPMENT_PROGRESS.md`](DEVELOPMENT_PROGRESS.md) — phase-by-phase build log
- [`HARDWARE_DOCK_SPEC.md`](HARDWARE_DOCK_SPEC.md) — ESP32 BLE dock specification
- [`docs/AI_DEVELOPMENT_CONTEXT.md`](docs/AI_DEVELOPMENT_CONTEXT.md) — product & architecture context
- [`docs/screenshots/`](docs/screenshots/) — all captures from the running build

---

*MemoryBridge is a hackathon prototype. It is not a medical device and makes no clinical claims. All demo data is fictional.* 🦦
