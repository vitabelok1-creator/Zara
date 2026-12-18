# Zara development status

## Version 0.6.0 — live audio visualization and panel state
- [x] Feed Android speech-recognition audio-level callbacks into the floating waveform
- [x] Replace the decorative-only waveform amplitude with live microphone-level response
- [x] Persist whether the panel service is active so the app button can resynchronize after panel close or notification stop
- [ ] Verify cloud build
- [ ] Test live waveform responsiveness and panel state recovery on Xiaomi 14T Pro
- [ ] Verify Android foreground-service and overlay behavior across app lifecycle changes

## Version 0.5.0 — floating status panel
- [x] Add a separate Android overlay service for the floating Zara panel
- [x] Add a draggable dark translucent panel with purple styling
- [x] Add a softly animated waveform visualization
- [x] Show current recognition status and recognized text in the panel
- [x] Add collapse and close controls
- [x] Add a home-screen control to enable or disable the panel
- [x] Request Android overlay permission when the user enables the panel
- [x] Add an ongoing notification while the floating panel service is active, with a stop action
- [ ] Verify cloud build
- [ ] Test overlay permission, drag, collapse, close and notification on Xiaomi 14T Pro
- [ ] Connect panel state to a true background wake-word service
- [x] Replace decorative waveform with live microphone-level visualization (implemented in 0.6.0)
- [ ] Add actual Russian wake-word detection for «Зара»


## Version 0.4.0 — live speech transcript foundation
- [x] Enable partial speech results where the Android recognition service supports them
- [x] Update the transcript while the user is speaking
- [x] Show a live recognition status
- [x] Verify cloud build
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
This version executes a small, explicit set of safe commands locally. It is not yet a general AI agent and cannot tap arbitrary controls inside other apps. Voice recognition depends on the Android speech recognition service. The floating window is introduced in 0.5.0. Version 0.6.0 connects its waveform to the audio-level callbacks from the foreground activity's speech recognizer. The floating window is still only a status surface and does not itself keep the microphone listening. Always-on wake phrase detection is not included yet. Live partial transcript availability depends on the Android speech recognition provider; some providers may only return a final result.


## Version 0.7.0 — background wake-word foundation
- Added a user-started microphone foreground service with an ongoing notification and Stop action.
- Added first-run download and extraction of the Russian Vosk small model (approximately 45 MB).
- Added local keyword recognition for «Зара».
- The service must be started from the visible app after microphone permission is granted; Android microphone foreground-service rules apply.
- This stage detects the wake phrase and updates the notification. It does not yet capture and execute the spoken command after the wake phrase; that is the next stage.
- Device behavior, Xiaomi battery restrictions, recognition accuracy, and model download require on-device testing.


## Version 0.8.0 — background command capture
- [x] After detecting «Зара», switch Vosk from wake-word grammar to free-form Russian command recognition.
- [x] Save the recognized command locally and show it in the ongoing notification.
- [x] Open Zara from the notification and hand the captured command to the existing safe command router.
- [ ] Verify command capture, notification handoff, and wake-listener restart on the target phone.
- Note: Android does not guarantee that an app may launch another app directly from the background. This version requires tapping the Zara notification to execute the captured command while the app is backgrounded.


## Version 0.9.0 — Android Accessibility controls
- [x] Add an AccessibilityService that the user explicitly enables in Android Settings.
- [x] Add text-based click, focused-field text entry, vertical scroll gestures, and Back navigation.
- [x] Add voice command routes for «нажми ...», «введи ...», «прокрути вверх/вниз», and «назад».
- [x] Add a direct shortcut to Android Accessibility Settings from Zara settings.
- [ ] Verify the service and actions on Xiaomi 14T Pro and across third-party apps.
- Limitations: only exposed/visible accessibility nodes can be targeted; protected screens and apps may block access. Text entry requires an already focused editable field.

 
## Version 1.0.0 — first integrated assistant release
- [x] Combine Russian voice input, local background wake-word detection, post-wake command capture, notification handoff, and the command router.
- [x] Add AccessibilityService actions for visible UI taps, focused text entry, scrolling, and Back navigation.
- [x] Add settings status for microphone background mode and Accessibility permission.
- [x] Add an explicit safety block for sending, deleting, purchasing, and payment/transfer commands; these actions are not executed.
- [x] Improve wake-listener error cleanup and service state reporting.
- [ ] Verify all behavior on the target Xiaomi device before calling the release device-tested.
 
## 1.0.0 scope and known limitations
- Zara is a working assistant foundation, not yet a general-purpose LLM agent.
- The background Vosk listener and command recognition are local after the Russian model is downloaded.
- When Zara is in the background, Android requires the user to tap the Zara notification to open the app and execute the captured command; automatic launching of other apps from the background is not guaranteed.
- The AccessibilityService must be enabled manually. Only accessible/visible controls can be targeted; secure screens and some apps block automation.
- Search commands and app launching still use the Android intents/router already implemented; there is no universal web/video/image research agent yet.
- No paid AI API is configured. Local Qwen/llama.cpp and an optional free-tier cloud fallback remain planned follow-up work.
- Battery use, false wake-ups, recognition quality, Android 14+ foreground microphone behavior, and Xiaomi autostart/battery settings require real-device testing.
