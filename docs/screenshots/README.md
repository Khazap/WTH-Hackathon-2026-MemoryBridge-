# Screenshots — MemoryKaki current build (2026-11-29)

Real captures from the running app, `Medium_Phone_API_37.0` emulator, debug build
with the seeded fictional demo persona ("Mr Tan" — synthetic data, no real personal
information). The emulator has no real microphone audio, so speech states show the
controlled fallback/error UI that the app itself produces; true STT/TTS quality needs
a physical device.

| File | Screen / state |
|---|---|
| `01_home.png` | Home — otter companion, greeting, primary mic button, suggestion chips, bottom navigation |
| `02_talk_listening.png` | Talk — recognizer active ("I'm listening. Take your time.", Continue/Stop controls) |
| `03_talk_error_fallback.png` | Talk — controlled recognition-error state with text-fallback prompt |
| `04_assistant_reply.png` | Talk — assistant reply shown as readable subtitle transcript |
| `05_more_menu.png` | "More" panel — Games / Memories / Family / Reminders entries |
| `06_games.png` | Games hub — 11 activities grid |
| `07_kopitiam.png` | Kopitiam game entry with in-context camera permission request |
| `08_kopitiam_intro.png` | Kopitiam — intro/instructions (REMEMBER · PREPARE · SERVE phases) |
| `09_kopitiam_camera.png` | Kopitiam — after "Start camera" (WebView; MediaPipe hand tracking) |
| `10_memories.png` | My Memories — life-story categories tree |
| `11_family.png` | Family records list |
| `12_reminders.png` | Reminders screen |
| `13_caregiver_pin.png` | Caregiver mode — demo PIN gate (PIN 1234) |
| `14_caregiver_tabs.png` | Caregiver mode — tabs (Profile/Family/Reminders/Activity) |

Captured with `adb exec-out screencap` while driving the UI with `adb input` +
`uiautomator` dumps.

## Not captured

- Hardware dock (ESP32 + blue LED) — no physical device on this side; see
  `HARDWARE_DOCK_SPEC.md` and `docs/AI_DEVELOPMENT_CONTEXT.md` §13 for the confirmed
  BLE contract. No enclosure photos/renders exist in the repository.
- Physical-device audio states (real recognition, TTS voice).

## To re-capture or extend

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb install -r app\build\outputs\apk\debug\app-debug.apk
& $adb shell am start -n com.example.memorybridge/.MainActivity
& $adb exec-out screencap -p > docs\screenshots\<name>.png
```
Navigate by `adb shell input tap <x> <y>` using `uiautomator dump` to find bounds.
The original standalone Kopitiam prototype reference is preserved at
`references/MemoryBridge_Kopitiam_V7.html`; the integrated version is
`app/src/main/assets/kopitiam/index.html` (identified separately on purpose).
