#!/bin/bash
set -euo pipefail
S=$(realpath "${SDK:-../../../../sdk}")
export PATH="$S/platform-tools:$PATH"
[[ $(adb get-serialno) == emulator-* ]] || exit 2
test -s "$1"
adb install -r "$S/Zara-arm64-v8a.apk"
adb install -r "$S/probe.apk"
adb shell mkdir -p /sdcard/Android/data/ru.zara.mobile/files
adb push "$1" /sdcard/Android/data/ru.zara.mobile/files/Baya.zip
adb shell am instrument -w ru.zara.audio.test/ru.zara.local.Probe
adb logcat -d -s ZaraVoice:I ZaraBench:I
