#!/bin/bash
set -eu
S=${SDK:-$PWD/../../sdk}
mkdir -p "$S"
cd "$S"
download(){
 if [ ! -s "$2" ];then curl --fail --location --retry 2 "$1" -o "$2.tmp";mv "$2.tmp" "$2";fi
}
google=https://dl.google.com/android/repository
maven=https://repo.maven.apache.org/maven2
download $google/platform-35_r02.zip platform.zip
download $google/build-tools_r35_linux.zip tools.zip
download $maven/org/json/json/20240303/json-20240303.jar json.jar
download $maven/org/eclipse/jdt/ecj/3.39.0/ecj-3.39.0.jar ecj.jar
download https://dl.google.com/dl/android/maven2/com/android/tools/r8/8.7.18/r8-8.7.18.jar r8.jar
download $maven/com/alphacephei/vosk-android/0.3.75/vosk-android-0.3.75.aar vosk.aar
download $maven/net/java/dev/jna/jna/5.18.1/jna-5.18.1.aar jna.aar
download https://alphacephei.com/vosk/models/vosk-model-small-ru-0.22.zip ru.zip
sha256sum -c <<'HASH'
961d5ff98a17f4aa6de69864d0aa71fa5bac682301d2b5d17a3f24c5c99a46d4  ru.zip
ab2f8b91ac8051561aa325546b35fed9a68b36b8121bac5c6fb927525c4adfad  vosk.aar
7f053e3ec99e14dd71259c82c1c8a02738d64a13c31226b2acc170f3060951e0  jna.aar
HASH
unzip -qo platform.zip
unzip -qo tools.zip
unzip -qo vosk.aar -d vosk-android-0.3.75
unzip -qo jna.aar -d jna-5.18.1
download $google/android-ndk-r27c-linux.zip ndk.zip
unzip -qo ndk.zip
download https://codeload.github.com/ggml-org/llama.cpp/tar.gz/refs/tags/b12099 llama.tar.gz
tar xf llama.tar.gz
abi=${ABI:-arm64-v8a}
flags=(-DGGML_CPU_ARM_ARCH=armv8.2-a+dotprod+fp16)
if [ "$abi" = x86_64 ];then flags=(-DGGML_AVX=OFF -DGGML_AVX2=OFF -DGGML_BMI2=OFF -DGGML_FMA=OFF -DGGML_F16C=OFF);fi
cmake -S llama.cpp-b12099 -B build-$abi -G Ninja \
 -DCMAKE_TOOLCHAIN_FILE="$S/android-ndk-r27c/build/cmake/android.toolchain.cmake" \
 -DANDROID_ABI=$abi -DANDROID_PLATFORM=android-26 -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON \
 -DANDROID_STL=c++_static -DCMAKE_BUILD_TYPE=Release -DCMAKE_EXE_LINKER_FLAGS_RELEASE=-s -DBUILD_SHARED_LIBS=OFF \
 -DGGML_NATIVE=OFF -DGGML_OPENMP=OFF -DGGML_LLAMAFILE=OFF "${flags[@]}" \
 -DLLAMA_OPENSSL=OFF -DLLAMA_BUILD_TESTS=OFF -DLLAMA_BUILD_EXAMPLES=OFF \
 -DLLAMA_BUILD_UI=OFF -DLLAMA_USE_PREBUILT_UI=OFF -DLLAMA_BUILD_APP=OFF
cmake --build build-$abi --target llama-server -j4
download $maven/org/pytorch/pytorch_android_lite/2.1.0/pytorch_android_lite-2.1.0.aar lite.aar
download $maven/com/facebook/fbjni/fbjni-java-only/0.2.2/fbjni-java-only-0.2.2.jar fb.jar
download $maven/com/facebook/soloader/nativeloader/0.10.5/nativeloader-0.10.5.jar loader.jar
sha256sum -c <<'HASH'
6631f0010249852d0979b40690559361a7c4092d5ee4e2aebb2db87b0b1d0973  lite.aar
7904e1c270fc2efafa7232001fbd5adb0521f624ee3a6e548d1efbcb5f30bcdf  fb.jar
971ded86009c0ac56fb2275e128f852e7dcbc41a40cd799688f8a1aebde5195d  loader.jar
HASH
unzip -qo lite.aar -d lite
