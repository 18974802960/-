#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
node ci/test.cjs
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
B="$SDK/build-tools/35.0.0"
JAR="$SDK/platforms/android-35/android.jar"
if ! test -f "$JAR" || ! test -x "$B/aapt2"; then
  "$SDK/cmdline-tools/latest/bin/sdkmanager" "platforms;android-35" "build-tools;35.0.0"
fi
mkdir -p build/classes build/dex out
"$B/aapt2" compile --dir android/res -o build/res.zip
"$B/aapt2" link -I "$JAR" --manifest android/AndroidManifest.xml -A build/assets -o build/base.apk build/res.zip
javac -encoding UTF-8 -source 8 -target 8 -classpath "$JAR" -d build/classes android/src/*.java
jar cf build/app.jar -C build/classes .
"$B/d8" --min-api 29 --lib "$JAR" --output build/dex build/app.jar
(cd build/dex && zip -q -0 ../base.apk classes.dex)
"$B/zipalign" -f -p 4 build/base.apk build/ready.apk
keystore="${JIANLIU_KEYSTORE:-build/local-test.jks}"
export STORE_PASS="${JIANLIU_STORE_PASS:-$(openssl rand -hex 24)}"
if [[ -z "${JIANLIU_KEYSTORE:-}" ]]; then
  keytool -genkeypair -alias jianliu -keystore "$keystore" -storepass:env STORE_PASS -keypass:env STORE_PASS -keyalg RSA -keysize 3072 -validity 7300 -dname "CN=Jianliu Test Build" -noprompt
fi
"$B/apksigner" sign --ks "$keystore" --ks-pass env:STORE_PASS --out out/Jianliu-Android.apk build/ready.apk
"$B/apksigner" verify --verbose --print-certs out/Jianliu-Android.apk
"$B/zipalign" -c 4 out/Jianliu-Android.apk
"$B/aapt" dump badging out/Jianliu-Android.apk
sha256sum out/Jianliu-Android.apk

if [[ "${GITHUB_ACTIONS:-}" == true ]]; then source ci/device.sh; fi
