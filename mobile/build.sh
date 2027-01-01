#!/bin/bash
set -euo pipefail
S=$(realpath "${SDK:-$PWD/../../sdk}")
B="$S/android-15"
A="$S/android-35/android.jar"
O=$(mktemp -d "$S/out.XXXXXXXX")
V="$S/vosk-android-0.3.75"
J="$S/jna-5.18.1"
ABI=${ABI:-arm64-v8a}
case $ABI in
  arm64-v8a|x86_64) targets=("$ABI");;
  universal) targets=(arm64-v8a x86_64);;
  *) echo "Unsupported ABI" >&2;exit 2;;
esac
mkdir -p "$O/classes" "$O/assets"
java -jar "$S/ecj.jar" -nowarn -1.8 -bootclasspath "$A:$B/core-lambda-stubs.jar" -proc:none -cp "$A:$V/classes.jar:$J/classes.jar:$S/lite/classes.jar:$S/fb.jar:$S/loader.jar" -d "$O/classes" src/*.java
"$B/aapt2" compile --dir res -o "$O/res.zip"
"$B/aapt2" link -I "$A" --manifest AndroidManifest.xml -o "$O/raw.apk" "$O/res.zip"
for arch in "${targets[@]}";do
  mkdir -p "$O/lib/$arch"
  cp "$V/jni/$arch/libvosk.so" "$J/jni/$arch/libjnidispatch.so" "$O/lib/$arch/"
  cp "$S/lite/jni/$arch/"*.so "$O/lib/$arch/"
  cp "$S/build-$arch/bin/llama-server" "$O/lib/$arch/libllama_server.so"
done
cp licenses/*.txt "$S/ru.zip" "$O/assets/"
cd "$O"
java -cp "$S/r8.jar" com.android.tools.r8.D8 --min-api 30 --lib "$A" --output . classes/ru/zara/local/*.class "$V/classes.jar" "$J/classes.jar" "$S/lite/classes.jar" "$S/fb.jar" "$S/loader.jar"
zip -q -X -0 raw.apk classes.dex assets/ru.zip
# The PIE server must run from nativeLibraryDir. The manifest requests extraction.
zip -q -X -9 raw.apk assets/*.txt lib/*/*.so
"$B/zipalign" -P 16 -f 4 raw.apk aligned.apk
(cd "$OLDPWD" && SDK="$S" python3 tests/privacy.py "$O/aligned.apk")
"$B/apksigner" sign --ks "${ZARA_KEYSTORE:-$S/../signing/zara.p12}" \
  --ks-pass "file:${ZARA_PASSWORD_FILE:-$S/../signing/password}" \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --v4-signing-enabled false --out Zara.apk aligned.apk
"$B/zipalign" -c -P 16 4 Zara.apk
"$B/apksigner" verify --verbose --print-certs Zara.apk
# Force verification of older signatures too, without changing the manifest minSdk.
"$B/apksigner" verify --min-sdk-version 23 --verbose Zara.apk
cp Zara.apk "$S/Zara-$ABI.apk"
