# Zara Android app

This directory contains the clean Zara Android application, separate from the legacy Jarvis project in the repository root.

## Current foundation

- Application name: Zara
- Android application ID: `com.zara.assistant`
- Kotlin + Android Gradle Plugin
- Minimum Android version: Android 8.0 (API 26)
- Minimal dark home screen with the purple Z identity
- No network permissions, API keys, or paid services in this starter

## Build

From the repository root:

```bash
./gradlew -p zara-app assembleDebug
```

The debug APK is written to `zara-app/app/build/outputs/apk/debug/app-debug.apk`.

This is the initial UI/build foundation only. Voice recognition, Android accessibility control, AI routing, and local models are not implemented yet.


## Zara 1.0.0 status
The first integrated release combines Russian speech input, a user-started local Vosk wake-word foreground service, post-wake command capture, notification handoff, and optional AccessibilityService controls. Enable the microphone listener from the visible app. On Android versions with microphone foreground-service restrictions, it cannot be started silently from the background. To execute a command captured while the app is backgrounded, tap the ongoing Zara notification. Enable Accessibility manually in Android Settings to use tap, scroll, focused text entry, and Back commands.

This is not yet a general-purpose LLM agent. Local model integration, broad natural-language planning, direct background app launching, and device-specific reliability testing remain future work. Sensitive actions such as sending, deleting, purchases, and payments are deliberately not executed.
