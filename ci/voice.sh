#!/usr/bin/env bash
set -euo pipefail
root=$(pwd)
ndk="${ANDROID_NDK_HOME:-}"
if [[ ! -d "$ndk/toolchains" ]]; then ndk=$(find "$ANDROID_HOME/ndk/" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1); fi
bin="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
test -x "$bin/clang"
rev=e9e2e37c329dbe98bfeb27a1828ef9a71fa84f88
mkdir -p build/flite build/assets
curl --retry 3 -fsSL "https://codeload.github.com/festvox/flite/tar.gz/$rev" -o build/flite.tgz
tar -xf build/flite.tgz --strip-components=1 -C build/flite
cp build/flite/COPYING build/assets/Flite-COPYING.txt
cd build/flite
./configure --with-audio=none >configure.log
build_voice() {
  local abi="$1" triple="$2"
  local cc="$bin/${triple}29-clang"
  local dest="$root/build/lib/$abi"
  mkdir -p "$dest"
  for part in src lang/usenglish lang/cmulex lang/cmu_us_slt; do
    make -C "$part" -s CC="$cc" AR="$bin/llvm-ar" RANLIB="$bin/llvm-ranlib" TARGET_PLATFORM="$abi" CFLAGS="-O2 -fPIC -fcommon -w -Wno-error=implicit-function-declaration -Wno-error=incompatible-function-pointer-types -Wno-error=incompatible-pointer-types -Wno-error=int-conversion" >"make-$abi.log" 2>&1 || { tail -50 "make-$abi.log"; return 1; }
  done
  "$cc" -fPIC -shared -O2 -Wl,-z,max-page-size=16384 -Wl,--no-undefined -Iinclude "$root/android/native/voice.c" -L"build/$abi/lib" -Wl,--start-group -lflite_cmu_us_slt -lflite_usenglish -lflite_cmulex -lflite -Wl,--end-group -lm -o "$dest/libjlvoice.so"
  "$bin/llvm-strip" --strip-unneeded "$dest/libjlvoice.so"
  echo "Voice built for $abi"
}
build_voice arm64-v8a aarch64-linux-android &
arm=$!
build_voice x86_64 x86_64-linux-android
wait "$arm"
build_voice armeabi-v7a armv7a-linux-androideabi
