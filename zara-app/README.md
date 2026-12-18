# Zara Android app

A clean Kotlin Android assistant project in `zara-app/`, separate from the legacy Jarvis code in the repository root.

## Current release: 1.0.0

- Minimal dark home screen with the purple Z identity.
- Russian voice input and transcript.
- Local commands for opening supported apps, Android Settings/Home, YouTube video search, and web search.
- Optional draggable floating status panel with live microphone-level waveform.
- User-started background microphone foreground service.
- Local Vosk Russian wake-word detection for «Зара».
- After the wake phrase, local command recognition captures the next spoken command.
- Notification handoff: tap the ongoing Zara notification to open the app and execute the captured command.
- Optional AccessibilityService for visible text-based taps, focused-field text entry, vertical scrolling, and Back navigation.
- Explicit block on sending, deleting, purchasing, and financial commands.

## Required setup

1. Grant microphone permission.
2. Start background listening from the visible app with «ФОН».
3. Allow notifications.
4. Wait for the first-run Vosk Russian model download.
5. Enable Zara in Android Settings → Accessibility for cross-app taps, scrolling, text entry, and Back.
6. On Xiaomi devices, review Autostart and battery restrictions.

## Important Android limitations

Android restricts starting microphone foreground services from the background and launching activities from the background. Therefore, start listening from Zara while it is visible. If Zara captures a command while in the background, tap its ongoing notification to open the app and execute the command. Device-specific battery behavior is not guaranteed.

Accessibility cannot control every app or protected screen. Text entry requires a focused editable field. The current command router is rule-based and is not yet a general-purpose LLM agent. Local Qwen/llama.cpp, broader planning, and more robust hands-free execution are future work.

## Build

From the repository root:

```bash
./gradlew -p zara-app assembleDebug
```

APK output: `zara-app/app/build/outputs/apk/debug/app-debug.apk`.

See `FOUNDATION_STATUS.md` and `TEST_PLAN_1.0.0.md` for current status and device checks.
