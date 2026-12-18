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
