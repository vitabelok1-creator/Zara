#!/bin/bash
# Run from mobile/. Build a local PCM synthesizer with the same NDK as llama.
set -euo pipefail
src=$PWD/elena
sdk=$(realpath "${SDK:-$PWD/../../sdk}")
abi=${ABI:-arm64-v8a}
mkdir -p "$sdk/rh"
cd "$sdk/rh"
fetch() {
  if [ ! -d "$1" ];then
    mkdir -p "$1.tmp"
    curl -fsSL --retry 3 "https://codeload.github.com/RHVoice/$1/tar.gz/$2" | tar xz --strip-components=1 -C "$1.tmp"
    mv "$1.tmp" "$1"
  fi
}
fetch RHVoice 0bfd231900b47805304923da98904af1c4e984d9
fetch Russian 3483d43d9365a668789712f0842ae726d9a2c0c5
fetch elena-rus 111ea945b03a995b4029c760c996bd35535dfca0
if [ ! -d boost ];then
  curl -fsSL --retry 3 https://deb.debian.org/debian/pool/main/b/boost1.74/libboost1.74-dev_1.74.0+ds1-21_amd64.deb -o boost.deb
  echo 'ba14fe04d7f138f874bd3ab3a20c4fd1e9f654e271449b8f3e48d20f942dbb93  boost.deb' | sha256sum -c
  dpkg-deb -x boost.deb boost
fi
mkdir -p data/voices/Elena data/languages/Russian
cp -r elena-rus/{16000,24000,voice.*} data/voices/Elena
cp Russian/* data/languages/Russian/
(cd data && zip -q -9 -r "$sdk/elena.zip" .)
cmake -G Ninja -S "$src" -B "$abi" -DROOT="$PWD" \
 -DCMAKE_TOOLCHAIN_FILE="$sdk/android-ndk-r27c/build/cmake/android.toolchain.cmake" \
 -DANDROID_ABI="$abi" -DANDROID_STL=c++_static -DANDROID_PLATFORM=android-30
cmake --build "$abi" -j3
cp "$abi/elena" "$sdk/elena-$abi"
