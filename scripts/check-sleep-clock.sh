#!/usr/bin/env bash
# Read actual Android Surface buffers from the installed ARM64 release, without
# enabling an accessibility service or changing the system clock.
set -euo pipefail
cd "$(dirname -- "${BASH_SOURCE[0]}")/.."
if [[ ${ANDROID_SERIAL:-} != emulator-* || $(adb shell getprop ro.kernel.qemu) != 1 ||
      $(adb shell getprop ro.build.version.sdk) != 34 ]]; then
  echo 'Select the disposable API 34 ARM64-capable emulator with ANDROID_SERIAL.' >&2
  exit 1
fi
case "${1:-}" in
  '') mode=midnight ;;
  --live) mode=live ;;
  *) echo 'Usage: check-sleep-clock.sh [--live]' >&2; exit 1 ;;
esac
apk=$(adb shell pm path org.eink.inkprobe | sed -n 's/^package://p')
local_apk=app/build/outputs/apk/release/app-release.apk
if [[ -z "$apk" || $(adb shell sha256sum "$apk" | cut -d' ' -f1) != $(sha256sum "$local_apk" | cut -d' ' -f1) ]] ||
    ! adb shell dumpsys package org.eink.inkprobe | grep -F 'primaryCpuAbi=arm64-v8a' >/dev/null; then
  echo 'Install the matching signed arm64-v8a release on the emulator first.' >&2
  exit 1
fi
export JAVA_HOME="$PWD/.tools/jdk-17.0.21+9"
export PATH="$JAVA_HOME/bin:$PATH"
out=build/sleep-clock-check
classes=app/build/intermediates/javac/release/compileReleaseJavaWithJavac/classes
sdk=.tools/platform-37.2/android.jar
bt=.tools/build-tools-36.0.0
pkg=org.scriflow.clockcheck
host=org.eink.inkprobe.notebook.NotebookSleepSurfaceCheck\$Host
if adb shell pm path "$pkg" | grep -q '^package:'; then
  echo "The emulator already has $pkg installed. Use a fresh disposable emulator." >&2
  exit 1
fi
mkdir -p "$out/$mode"
tmp=$(mktemp -d "$out/probe-XXXXXXXX")
cleanup() {
  if [[ ${idle_setup:-} == yes ]]; then
    adb shell cmd deviceidle unforce
    adb shell cmd deviceidle whitelist "-$pkg"
    adb shell dumpsys battery reset
    adb shell input keyevent KEYCODE_WAKEUP
    for key in allow_while_idle_compat_quota allow_while_idle_compat_window; do
      adb shell device_config delete alarm_manager "$key"
    done
  fi
  if [[ ${installed:-} == yes ]]; then adb uninstall "$pkg"; fi
  rm -rf "$tmp"
}
trap cleanup EXIT
mkdir -p "$tmp/classes" "$tmp/dex"
javac --release 8 -classpath "$sdk:$classes" -d "$tmp/classes" tools/NotebookSleepSurfaceCheck.java
"$bt/d8" --min-api 29 --lib "$sdk" --classpath "$classes" --output "$tmp/dex" \
  "$tmp"/classes/org/eink/inkprobe/notebook/NotebookSleepSurfaceCheck*.class
# A short-lived, test-only host uses a separate UID and key. It has no access
# to Scriflow data. The clock code and artwork come from the installed release.
cat > "$tmp/AndroidManifest.xml" <<EOF
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="$pkg">
  <uses-sdk android:minSdkVersion="29" android:targetSdkVersion="29"/>
  <uses-permission android:name="android.permission.WAKE_LOCK"/>
  <queries><package android:name="org.eink.inkprobe"/></queries>
  <application android:testOnly="true" android:debuggable="true" android:allowBackup="false">
    <activity android:name="$host" android:exported="true"/>
  </application>
</manifest>
EOF
"$bt/aapt2" link --manifest "$tmp/AndroidManifest.xml" -I "$sdk" -o "$tmp/host.apk"
jar uf "$tmp/host.apk" -C "$tmp/dex" classes.dex
"$bt/zipalign" 4 "$tmp/host.apk" "$tmp/aligned.apk"
keytool -genkeypair -keystore "$tmp/test.p12" -storepass testonly -alias probe -keyalg RSA \
  -validity 1 -dname 'CN=Temporary Emulator Check'
"$bt/apksigner" sign --ks "$tmp/test.p12" --ks-pass pass:testonly --out "$tmp/check.apk" "$tmp/aligned.apk"
adb install -t --abi arm64-v8a "$tmp/check.apk"
installed=yes
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
live=false
if [[ $mode == live ]]; then
  # Model Android 10's nine-minute idle limit on an otherwise stock API 34 image.
  for key in allow_while_idle_compat_quota allow_while_idle_compat_window; do
    [[ $(adb shell device_config get alarm_manager "$key") == null ]] || {
      echo "Use an emulator with default alarm settings ($key is customized)." >&2
      exit 1
    }
  done
  idle_setup=yes
  adb shell device_config put alarm_manager allow_while_idle_compat_quota 1
  adb shell device_config put alarm_manager allow_while_idle_compat_window 540000
  adb shell cmd deviceidle whitelist "+$pkg"
  live=true
fi

start=$(adb shell date +%s).000
adb shell "am start -W -n '$pkg/$host' --ez live $live"
wait_for_check() {
  timeout "$1" adb logcat -T "$start" -s ScriflowClockCheck -e "FAIL|$2" -m 1 -v raw
}
if [[ $mode == live ]]; then
  first=$(wait_for_check 25 'frame 0')
  [[ $first == *'frame 0'* ]] || { echo "$first" >&2; exit 1; }
  adb shell 'dumpsys battery unplug; input keyevent KEYCODE_SLEEP; cmd deviceidle force-idle deep'
fi
result=$(wait_for_check 370 'PASS')
adb logcat -T "$start" -d -s ScriflowClockCheck | tee "$out/$mode/check.log"
[[ $result =~ PASS\ ([0-9]+) ]] || exit 1
frames=${BASH_REMATCH[1]}
for ((i=0; i<frames; ++i)); do
  adb exec-out run-as "$pkg" cat "files/frame-$i.png" > "$out/$mode/frame-$i.png"
  [[ -s "$out/$mode/frame-$i.png" ]]
done
echo "Clock frames saved to $out/$mode"
