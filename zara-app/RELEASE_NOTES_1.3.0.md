# Zara 1.3.0

## Unified assistant

- Local Qwen 1.7B is shared by chat and voice-command understanding.
- Voice commands use recent chat context when interpreting follow-up requests.
- Voice command results are saved in the same local conversation history as chat messages.
- Chat supports Russian speech dictation through Android SpeechRecognizer.
- Conversation history is stored locally on the device (last 100 messages).
- Local inference is serialized so chat and command interpretation do not call the native model simultaneously.
- Qwen unload is serialized with inference and runs off the UI thread before model deletion.

## Safety and limitations

- Device actions are restricted to an allowlist.
- Sending messages, purchases, payments, deletion, and other sensitive operations are not automated.
- Screen interaction requires Android Accessibility permission.
- Background wake-word operation depends on Android microphone foreground-service and battery policies.
- Qwen model weights are downloaded separately; they are not included in the APK.

## Verification still required

- Complete a successful Android debug build for this exact commit.
- Install on the target Xiaomi device and test model download, model loading, chat responses, voice dictation, voice commands, shared context, and background behavior.
