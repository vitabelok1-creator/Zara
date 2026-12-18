# Zara development status

## Version 0.2.0 — voice input foundation
- [x] Isolated Android project under `zara-app/`
- [x] Minimal dark home screen with purple Z
- [x] Launcher icon
- [x] Android microphone permission declaration
- [x] Push-to-talk voice input using Android SpeechRecognizer
- [x] Russian language preference (`ru-RU`)
- [x] Display recognized speech on screen
- [x] User-facing handling for common recognition errors
- [ ] Verify cloud build
- [ ] Test voice recognition on Xiaomi 14T Pro
- [ ] Add local command router (safe, deterministic commands first)
- [ ] Add AccessibilityService actions with user-granted permission
- [ ] Add AI intent understanding
- [ ] Add background wake-word detection after foreground voice input is stable

The app now has push-to-talk speech recognition, not always-on listening. Recognition quality and offline availability depend on the speech recognition service installed on the Android device and may require internet access. Zara displays recognized words only; it does not execute commands yet.
