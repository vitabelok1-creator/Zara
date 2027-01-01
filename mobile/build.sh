#!/bin/bash
set -eu
S=${SDK:-$PWD/../../sdk}
B=$S/android-15
A=$S/android-35/android.jar
O=$(mktemp -d "$S/out.XXXXXXXX")
V=$S/vosk-android-0.3.75
J=$S/jna-5.18.1
mkdir -p $O/{classes,assets,lib/${ABI:-arm64-v8a}}
java -jar $S/ecj.jar -nowarn -1.8 -bootclasspath "$A:$B/core-lambda-stubs.jar" -proc:none  -cp "$A:$V/classes.jar:$J/classes.jar" -d $O/classes src/*.java
$B/aapt2 compile --dir res -o $O/res.zip
$B/aapt2 link -I "$A" --manifest AndroidManifest.xml -o $O/raw.apk $O/res.zip
cp $V/jni/${ABI:-arm64-v8a}/* $J/jni/${ABI:-arm64-v8a}/* $O/lib/${ABI:-arm64-v8a}/
cp "${SERVER:-$S/build-${ABI:-arm64-v8a}/bin/llama-server}" $O/lib/${ABI:-arm64-v8a}/libllama_server.so
cd $O
cp "$OLDPWD"/licenses/*.txt assets/
cp $S/ru.zip assets/
java -cp $S/r8.jar com.android.tools.r8.D8 --min-api 30 --lib "$A" --output . classes/ru/zara/local/*.class $V/classes.jar $J/classes.jar
zip -q -0 raw.apk classes.dex assets/* lib/*/*
$B/zipalign -f 4 raw.apk aligned.apk
$B/apksigner sign --ks $S/../mobile.p12 --ks-pass file:$S/../signpass --out Zara.apk aligned.apk
$B/apksigner verify --verbose --print-certs Zara.apk
cp Zara.apk "$S/Zara-${ABI:-arm64-v8a}.apk"
