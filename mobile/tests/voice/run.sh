#!/bin/bash
set -eu
sdk=${SDK:-$PWD/../../sdk}
out=$(mktemp -d)
# Use the real Speech implementation with package-local substitutes for Android APIs.
sed '/^import android/d' src/Speech.java >"$out/Speech.java"
java -jar "$sdk/ecj.jar" -1.8 -proc:none -d "$out" tests/voice/Fakes.java "$out/Speech.java" src/Route.java src/Phrases.java
java -ea -cp "$out" ru.zara.local.Check
