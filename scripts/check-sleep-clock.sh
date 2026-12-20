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
sdk=.tools/platform-37.2
mkdir -p "$out/classes" "$out/dex" "$out/$mode"
javac -encoding UTF-8 -source 8 -target 8 -classpath "$sdk/android.jar:$sdk/optional/android.test.mock.jar:$classes" \
  -d "$out/classes" tools/NotebookSleepSurfaceCheck.java
.tools/build-tools-36.0.0/d8 --min-api 34 --lib "$sdk/android.jar" --classpath "$classes" \
  --output "$out/dex" "$out"/classes/org/eink/inkprobe/notebook/NotebookSleepSurfaceCheck*.class
jar cf "$out/check.jar" -C "$out/dex" classes.dex
remote=$(adb shell mktemp -d /data/local/tmp/scriflow-clock-XXXXXXXX)
[[ "$remote" == /data/local/tmp/scriflow-clock-???????? ]]
trap 'adb shell rm -rf "$remote"' EXIT
adb push "$out/check.jar" "$remote/" >/dev/null
adb shell "cd $remote && CLASSPATH=$remote/check.jar:/system/framework/android.test.mock.jar:$apk app_process /system/bin org.eink.inkprobe.notebook.NotebookSleepSurfaceCheck $mode"
adb pull "$remote/." "$out/$mode/" >/dev/null
echo "Clock frames saved to $out/$mode"
