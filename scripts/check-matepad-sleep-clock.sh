#!/usr/bin/env bash
# Exercise the real MatePad sleep window on both sides of the firmware cutoff.
# Run from the Scriflow desktop with USB connected and the sleep clock enabled.
set -euo pipefail
if [[ $# != 1 || ( $1 != --charging && $1 != --simulate-unplugged ) || -z ${ANDROID_SERIAL:-} ]]; then
  echo 'Usage: ANDROID_SERIAL=<MatePad serial> bash scripts/check-matepad-sleep-clock.sh --charging|--simulate-unplugged' >&2
  exit 2
fi

# Keep the test and recovery together on the tablet. Do not force device idle,
# change the clock, unlock the device, or alter the battery optimization list.
adb -s "$ANDROID_SERIAL" shell -T "mode=${1#--} sh -s" <<'DEVICE'
set -eu
: "${mode:?Select charging or simulated unplugging}"
fail() { echo "FAIL $*" >&2; exit 1; }
if [ "$(getprop ro.product.model)" != HMW-W09 ] || [ "$(getprop ro.build.version.sdk)" != 29 ]; then
  fail "Select the Android 10 HMW-W09."
fi
dumpsys window | grep 'mCurrentFocus=' | grep -q 'org.eink.inkprobe.notebook.NotebookDesktopActivity' ||
  fail "Open the Scriflow desktop first."
settings get secure enabled_accessibility_services | grep -q 'org.eink.inkprobe.notebook.NotebookSleepService' ||
  fail "Enable the Scriflow sleep clock first."
battery=$(dumpsys battery)
echo "$battery" | grep -q 'UPDATES STOPPED' && fail "Battery reporting is already overridden."
echo "$battery" | grep -q 'USB powered: true' || fail "Connect USB power."
echo "$battery" | grep -Eq 'status: (2|5)$' || fail "Start while charging or fully charged."

powered=true
cleanup() {
  if [ "$powered" = false ]; then dumpsys battery reset; fi
  input keyevent KEYCODE_WAKEUP
}
trap cleanup EXIT
trap 'exit 1' INT HUP TERM
if [ "$mode" = simulate-unplugged ]; then
  powered=false
  dumpsys battery unplug
  dumpsys battery set status 3
  sleep 1
fi
echo "Testing $mode at $(date +%T)"
input keyevent KEYCODE_SLEEP

sample() {
  power=$(dumpsys power)
  panel=$(echo "$power" | sed -n 's/^Display Power: state=//p')
  dream=$(dumpsys dreams | sed -n 's/^mCurrentDreamDozeScreenState=//p')
  layer=$(dumpsys SurfaceFlinger --list | grep '^SurfaceView - Scriflow sleep clock#' || true)
  frame=
  if [ -n "$layer" ]; then
    # The submission time can advance even when the last presentation is stale.
    frame=$(dumpsys SurfaceFlinger --latency "$layer" |
      awk 'NF == 3 && $1 > 0 && $2 > 0 && $2 !~ /^9223372036/ { last=$2 } END { print last }')
  fi
  next=$(dumpsys alarm | grep -A 3 'RTC_WAKEUP .*org.eink.inkprobe' |
    grep -F -A 1 'tag=*walarm*:org.eink.inkprobe.SLEEP_CLOCK_MINUTE' |
    sed -n 's/.* when=//p' | head -n 1)
  echo "$(date +%T) display=$panel dream=$dream lastFrame=${frame:-none} nextAlarm=${next:-none}"
  echo "$power" | grep -q "mIsPowered=$powered" || fail "Power state changed."
  echo "$power" | grep -q 'mWakefulness=Dozing' || fail "Sleep ended."
  if [ "$panel" != DOZE ] || [ -z "$frame" ] || [ -z "$next" ]; then
    fail "The sleep clock lost its dozing display, presented frame or minute alarm."
  fi
}

sleep 3
sample
sleep 32
sample
now=$(date +%s)
boundary=$((now - now % 60 + 60))
for tick in 1 2; do
  previous=$frame
  sleep $((boundary + 3 - $(date +%s)))
  sample
  [ "$frame" != "$previous" ] || fail "No new clock frame on minute $tick."
  boundary=$((boundary + 60))
  [ "$next" = "$(date -d "@$boundary" '+%F %H:%M:%S').250" ] ||
    fail "Incorrect next alarm on minute $tick."
done
echo "PASS Two consecutive clock frames and minute alarms. Check the physical digits separately."
DEVICE
