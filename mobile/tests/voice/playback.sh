#!/bin/bash
set -eu
sdk=$(realpath "${SDK:-$PWD/../../sdk}")
out=$(mktemp -d)
ln -s "$(realpath "$1")" "$out/libelena.so"
ln -s "$sdk/elena.zip" "$out/elena.zip"
sed '/^import android/d' src/Elena.java >"$out/Elena.java"
java -jar "$sdk/ecj.jar" -1.8 -proc:none -d "$out" tests/voice/Playback.java "$out/Elena.java"
cd "$out"
java -ea ru.zara.local.Playback
