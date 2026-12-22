#!/usr/bin/env bash
# Sourced by android.sh to use the same per-run test certificate.
set -eo pipefail
mkdir -p build/probe/classes build/probe/dex
cat >build/probe/AndroidManifest.xml <<'XML'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="studio.jianliu.devicecheck">
 <uses-sdk android:minSdkVersion="29" android:targetSdkVersion="35"/>
 <application android:label="Jianliu Device Check"/>
 <instrumentation android:name="studio.jianliu.mobile.DeviceProbe" android:targetPackage="studio.jianliu.mobile"/>
</manifest>
XML
"$B/aapt2" link -I "$JAR" --manifest build/probe/AndroidManifest.xml -o build/probe/probe.apk
javac -encoding UTF-8 -source 8 -target 8 -classpath "$JAR:build/classes" -d build/probe/classes ci/DeviceProbe.java
jar cf build/probe/probe.jar -C build/probe/classes .
"$B/d8" --min-api 29 --lib "$JAR" --classpath build/app.jar --output build/probe/dex build/probe/probe.jar
(cd build/probe/dex && zip -q -0 ../probe.apk classes.dex)
"$B/zipalign" -f 4 build/probe/probe.apk build/probe/aligned.apk
"$B/apksigner" sign --ks "$keystore" --ks-pass env:STORE_PASS --out build/probe/signed.apk build/probe/aligned.apk
export PATH="$SDK/platform-tools:$SDK/emulator:$SDK/cmdline-tools/latest/bin:$PATH"
if [ -c /dev/kvm ]; then
  if ! command -v setfacl >/dev/null; then sudo apt-get install -y acl; fi
  sudo setfacl -m "u:$(id -un):rw" /dev/kvm
fi
IMG='system-images;android-34;google_apis;x86_64'
sdkmanager "$IMG" 'emulator' 'platform-tools' >build/sdk.log 2>&1 || { tail -40 build/sdk.log; exit 1; }
export ANDROID_USER_HOME="$HOME/.android"
export ANDROID_AVD_HOME="$HOME/.android/avd"
export ANDROID_EMULATOR_HOME="$HOME/.android"
mkdir -p "$ANDROID_AVD_HOME"
echo no | avdmanager create avd --force --name studio_test --package "$IMG" --device pixel_4 --path "$ANDROID_AVD_HOME/studio_test.avd"
avdmanager list avd
test -f "$ANDROID_AVD_HOME/studio_test.avd/config.ini"
printf 'avd.ini.encoding=UTF-8\npath=%s\ntarget=android-34\n' "$ANDROID_AVD_HOME/studio_test.avd" > "$ANDROID_AVD_HOME/studio_test.ini"
emulator -list-avds
adb start-server
emulator -avd studio_test -no-window -no-boot-anim -no-audio -no-snapshot -no-metrics -gpu swiftshader -cores 2 -memory 4096 >build/emulator.log 2>&1 &
EMU=$!
trap 'kill "$EMU" 2>/dev/null || true' EXIT
for n in {1..110}; do
  if ! kill -0 "$EMU" 2>/dev/null; then tail -80 build/emulator.log; exit 1; fi
  if [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; then break; fi
  sleep 3
done
adb shell input keyevent 82 || true
adb install --no-incremental -r out/Jianliu-Android.apk
adb install --no-incremental -r build/probe/signed.apk
adb logcat -c
timeout 300 adb shell am instrument -w studio.jianliu.devicecheck/studio.jianliu.mobile.DeviceProbe | tee build/report.txt
if grep -q 'Process crashed' build/report.txt && adb logcat -d >build/android.log && grep -q 'depends on provider com.google.android.gms/.fonts.provider.FontsProvider in dying proc' build/android.log; then
  echo 'System font service restarted during emulator boot. Re-run full validation after stabilization.'
  sleep 15
  timeout 300 adb shell am instrument -w studio.jianliu.devicecheck/studio.jianliu.mobile.DeviceProbe | tee build/report.txt
fi
if ! grep -q JIANLIU_OK build/report.txt; then
  adb logcat -b crash -d | tail -50 || true
  adb logcat -d -t 2000 | grep -Ei "AndroidRuntime|chromium|jianliu|MediaCodec|System.err" | tail -90 || true
  exit 1
fi
