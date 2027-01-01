#!/bin/bash
set -eu
S=$(realpath "${SDK:-../../../../sdk}")
A=$S/android-35/android.jar
B=$S/android-15
O=$(mktemp -d "$S/probe.XXXXXX")
C=$(ls -dt "$S"/out.*/classes|head -1)
java -jar "$S/ecj.jar" -nowarn -1.8 -bootclasspath "$A:$B/core-lambda-stubs.jar" -proc:none -cp "$C:$S/lite/classes.jar:$A" -d "$O" Probe.java
"$B/aapt2" link -I "$A" --manifest AndroidManifest.xml -o "$O/probe.apk"
cd "$O"
java -cp "$S/r8.jar" com.android.tools.r8.D8 --min-api 30 --lib "$A" --classpath "$C" --output . ru/zara/local/*.class
zip -q -X -0 probe.apk classes.dex
"$B/zipalign" -f 4 probe.apk aligned.apk
"$B/apksigner" sign --ks "${ZARA_KEYSTORE:-$S/../signing/zara.p12}" --ks-pass "file:${ZARA_PASSWORD_FILE:-$S/../signing/password}" --out "$S/probe.apk" aligned.apk
