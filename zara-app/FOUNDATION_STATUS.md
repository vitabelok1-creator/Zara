# Zara development status

## Version 0.4.0 — live speech transcript foundation
- [x] Enable partial speech results where the Android recognition service supports them
- [x] Update the transcript while the user is speaking
- [x] Show a live recognition status
- [ ] Verify cloud build
- [ ] Test partial transcript behavior on Xiaomi 14T Pro
- [ ] Add the agreed floating voice/status window and animated waveform
- [ ] Add a microphone foreground service with an actual Russian wake-word engine
- [ ] Show a persistent notification only while the background listener is genuinely active

## Version 0.3.0 — first voice command execution
- [x] Isolated Android project under `zara-app/`
- [x] Minimal dark home screen with purple Z
- [x] Push-to-talk voice input using Android SpeechRecognizer
- [x] Russian language preference (`ru-RU`)
- [x] Display recognized speech on screen
- [x] Local deterministic command router
- [x] Open Android Settings
- [x] Open YouTube and Chrome when installed
- [x] Return to the Android home screen
- [x] Search the web and search YouTube videos
- [x] Feedback for unsupported commands and missing apps
- [x] Verify cloud build
- [ ] Test voice commands on Xiaomi 14T Pro
- [ ] Add AccessibilityService actions with user-granted permission
- [ ] Add AI intent understanding for flexible natural-language commands
- [ ] Add background wake-word detection after foreground execution is stable

## Current limitations
This version executes a small, explicit set of safe commands locally. It is not yet a general AI agent and cannot tap arbitrary controls inside other apps. Voice recognition depends on the Android speech recognition service. The floating window and always-on wake phrase are not included yet. Live partial transcript availability depends on the Android speech recognition provider; some providers may only return a final result.
