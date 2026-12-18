# Zara development status

## 1.0.0 — first integrated assistant foundation

Implemented:
- Minimal dark interface with purple Z identity.
- Russian push-to-talk recognition using Android SpeechRecognizer, partial transcript where supported, and local command routing.
- App opening for YouTube and Chrome, Android Settings and Home navigation, YouTube video search, and web search.
- Draggable floating status panel with live microphone-level waveform, recognized text, collapse/close controls, and a persistent stop notification.
- User-started microphone foreground service with an ongoing notification.
- Local Vosk Russian model download on first start and local wake-word detection for «Зара».
- After the wake phrase, Vosk switches to free-form Russian command recognition and stores the captured command.
- Tapping the Zara notification opens the app and hands the captured command to the existing command router.
- Optional AccessibilityService: click visible text controls, enter text in the currently focused field, scroll vertically, and use Back.
- Settings dialog reports background-listener and Accessibility status.
- Potentially sensitive commands for sending, deleting, purchasing, payments, and money transfers are explicitly blocked.

Build:
- 0.7.0 background wake-word foundation: GitHub Actions build succeeded.
- 0.9.0 Accessibility layer: GitHub Actions build succeeded.
- 1.0.0 final build: pending latest workflow run.
- No physical-device test has been completed by the developer; all phone-specific behavior still needs user testing.

## Earlier milestones

- 0.1.0: clean Android app foundation and minimal Z interface.
- 0.2.0: microphone permission and Russian voice recognition.
- 0.3.0: first local command router and app/search intents.
- 0.4.0: partial speech transcript where the Android provider supports it.
- 0.5.0: floating status panel.
- 0.6.0: waveform level linked to speech-recognition audio callbacks.
- 0.7.0: Vosk-based local wake-word foreground service.
- 0.8.0: capture a spoken command after the wake phrase and hand it off through the notification.
- 0.9.0: AccessibilityService controls for visible UI elements.

## How to enable the main functions

1. Open Zara and grant microphone permission.
2. Tap «ФОН» while Zara is visible. Android requires the microphone foreground service to be started from a user-visible context.
3. Allow notifications so the ongoing status and stop action are visible.
4. Wait for the first-run Russian Vosk model download to finish.
5. Enable Zara under Android Settings → Accessibility if you want taps, scrolling, text entry, and Back navigation.
6. On Xiaomi, check Autostart and battery restrictions if the phone stops the listener.

## Limitations that remain

- Background execution is constrained by Android. When a command is captured while Zara is in the background, tap the Zara notification to open the app and execute it; Zara does not silently launch arbitrary apps from the background.
- A microphone foreground service and notification do not guarantee survival under every OEM battery policy or after force-stop/reboot.
- Vosk wake-word accuracy and Russian command transcription need testing in real rooms and with screen-off use.
- Accessibility can only act on controls exposed by the current app; secure screens and some apps block automation. Text entry requires a focused editable field.
- The current command router is rule-based, not a general LLM. It does not understand arbitrary multi-step tasks yet.
- No paid AI API is configured. Local Qwen/llama.cpp and an optional free-tier cloud fallback are future work.
- Sending messages, deleting content, purchasing, and financial actions are not implemented and remain blocked.


## 1.0.4 — compact home and chat foundation

Implemented:
- Removed the floating-window shortcut from the home screen; background and floating-window controls remain in the side menu/settings.
- Added a compact settings shortcut in the top-right corner.
- Added a thin violet activity ring around the central Z logo.
- Added a dedicated «Чат с Zara» entry in the side menu.
- Added a dark chat interface with message bubbles, text input, send action, and in-memory conversation for the current app session.
- The chat explicitly indicates that the AI model is not connected yet; it does not fabricate AI answers.

Build:
- Version 1.0.4 build validation is pending.
- The chat UI is a frontend foundation only. Local Qwen/llama.cpp integration, real model responses, and tool/action routing remain future work.


## 1.1.0 — local Qwen / llama.cpp integration in progress

Started:
- Added the upstream llama.cpp Android JNI/Kotlin inference layer at pinned revision e922afc6eaafefa3aafe1ef5a806643171b46841.
- Added a dedicated Android library module for local inference; model weights remain outside the APK.
- CI now installs Android NDK/CMake and fetches the pinned llama.cpp source before building.
- Target model: ggml-org/Qwen3-1.7B-GGUF, Q4_K_M (about 1.28 GB), downloaded on demand.

Not yet complete:
- The first native build must pass before model management and chat inference are wired into the UI.
- Model download, SHA-256 verification, progress/cancel controls, and on-device inference tests are pending.
- The app's previous rule-based voice router remains unchanged at this stage.
