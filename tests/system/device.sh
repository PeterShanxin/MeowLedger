#!/bin/bash
# Exercise the real app on an empty disposable emulator: update, first use, screens, rotation, capture rules.
# Usage: ANDROID_SERIAL=emulator-5554 bash tests/system/device.sh [BASE_APK]
# BASE_APK is an unsigned, aligned build of the previous release, used for the update check.
set -euo pipefail
cd "$(dirname "$0")/../.."
umask 077
[[ ${ANDROID_SERIAL:-} =~ ^emulator-[0-9]+$ ]] || { echo "Name one emulator in ANDROID_SERIAL." >&2; exit 2; }
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1 || test "$(adb shell getprop ro.boot.qemu | tr -d '\r')" = 1
test "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1
app=org.meow.pocket.preview
packages=$(adb shell pm list packages)
if [[ -z $packages || "$packages" = *$app* ]]; then
  echo "Use an empty disposable emulator." >&2
  exit 2
fi
tools=${BUILD_TOOLS:-$PWD/.tools/android-15}
out=build/device
mkdir -p "$out"

# One throwaway identity for the three packages, so that an update is possible.
sign_dir=$(mktemp -d)
trap 'rm -f -- "$sign_dir/test.p12"; rmdir -- "$sign_dir"' EXIT
export MEOW_TEMP_PASS
MEOW_TEMP_PASS=$(python3 -c 'import secrets; print(secrets.token_hex(24))')
keytool -genkeypair -keystore "$sign_dir/test.p12" -storetype PKCS12 -storepass:env MEOW_TEMP_PASS \
  -alias test -keyalg RSA -keysize 2048 -validity 7 -dname "CN=Disposable MeowLedger Test" 2>/dev/null
sign() { "$tools/apksigner" sign --ks "$sign_dir/test.p12" --ks-pass env:MEOW_TEMP_PASS --out "$2" "$1"; }
sign build/apk/aligned.apk "$out/new.apk"
sign build/probe/aligned.apk "$out/probe.apk"

stage() {
  local folder=${2:-$1}
  echo "== $1 ($folder)"
  adb shell am force-stop "$app"
  timeout 600 adb shell am instrument -w -r -e stage "$1" -e folder "$folder" \
    "$app.qa/paw.Probe" | tr -d '\r' > "$out/$folder.out" || true
  grep -E '^INSTRUMENTATION_STATUS: line=' "$out/$folder.out" | sed 's/^INSTRUMENTATION_STATUS: line=//' || true
  if ! grep -Fq "line=DONE $1" "$out/$folder.out"; then
    sed -n '/line=FAIL/,$p' "$out/$folder.out" | head -40
    # A system window left on top takes every touch, so name what is in front.
    adb shell dumpsys window | tr -d '\r' | grep -E 'mCurrentFocus|mFocusedApp' || true
    failed="${failed:-} $folder"
  fi
}
# Four cold starts after installing, without the first one.
launch_ms() {
  local i
  adb install -r "$1" >/dev/null
  for i in 1 2 3 4; do
    adb shell am force-stop "$app"
    sleep 1
    adb shell am start -W -n "$app/paw.Main" | tr -d '\r' | sed -n 's/^TotalTime: //p'
  done | tail -3
}
content_ms() {
  local i
  for i in 1 2 3; do
    adb shell am force-stop "$app"
    adb shell am instrument -w -r -e stage content "$app.qa/paw.Probe" | tr -d '\r' \
      | sed -n 's/^INSTRUMENTATION_STATUS: line=content //p'
  done
}
middle() { sort -n "$1" | sed -n "$(( ($(wc -l < "$1") + 1) / 2 ))p"; }

# The pictures sit in the app's private folder on this throwaway emulator.
# The first request can be dropped while a new emulator settles, so ask until it holds.
for attempt in $(seq 10); do
  adb root >/dev/null 2>&1 || true
  timeout 60 adb wait-for-device
  [ "$(adb shell id -u 2>/dev/null | tr -d '\r')" = 0 ] && break
  sleep 3
done
test "$(adb shell id -u | tr -d '\r')" = 0
# On a slow runner the emulator's own apps can stop responding, and their dialog would cover this one.
# A crash or a hang of the app under test still fails its stage.
adb shell settings put global hide_error_dialogs 1
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1 || true
pull_shots() { adb pull "/data/data/$app/files/shots" "$out/" >/dev/null || true; }

adb install "$out/probe.apk"
if [ -n "${1:-}" ]; then
  sign "$1" "$out/base.apk"
  adb install "$out/base.apk"
  stage seed
  adb install -r "$out/new.apk"
  stage upgraded
  # The machine gets faster and slower over a run, so the two builds take turns.
  rm -f "$out"/{before,after}.{ms,content}
  for round in 1 2 3; do
    launch_ms "$out/base.apk" >> "$out/before.ms"
    content_ms >> "$out/before.content"
    launch_ms "$out/new.apk" >> "$out/after.ms"
    content_ms >> "$out/after.content"
  done
  echo "Median cold start with the same book: previous $(middle "$out/before.ms") ms, this build $(middle "$out/after.ms") ms, 9 starts each"
  echo "Median time to the entries: previous $(middle "$out/before.content") ms, this build $(middle "$out/after.content") ms, 9 starts each"
  echo "Package size: previous $(stat -c %s "$out/base.apk"), this build $(stat -c %s "$out/new.apk") bytes"
  pull_shots
  adb uninstall "$app"
fi
adb install "$out/new.apk"
if [ "${RECORD:-}" = 1 ]; then
  adb shell screenrecord --bit-rate 4000000 --time-limit 60 /sdcard/guide.mp4 &
  guide_recorder=$!
  sleep 1
fi
stage first
if [ "${RECORD:-}" = 1 ]; then
  adb shell pkill -INT screenrecord || true
  wait "$guide_recorder" || true
  sleep 1
  adb pull /sdcard/guide.mp4 "$out/guide.mp4"
fi
stage restart
pull_shots
adb uninstall "$app"
adb install "$out/new.apk"
stage fill
stage screens
stage themes
stage protection
stage rotate
adb shell settings put system font_scale 2.0
stage screens screens-large-text
adb shell settings put system font_scale 1.0
for key in window_animation_scale transition_animation_scale animator_duration_scale; do
  adb shell settings put global $key 0
done
stage screens screens-reduced-motion
for key in window_animation_scale transition_animation_scale animator_duration_scale; do
  adb shell settings put global $key 1
done
adb shell cmd uimode night yes >/dev/null 2>&1 || true
stage screens screens-dark
adb shell cmd uimode night no >/dev/null 2>&1 || true
if [ "${RECORD:-}" = 1 ]; then
  adb shell screenrecord --bit-rate 8000000 --time-limit 60 /sdcard/tour.mp4 &
  recorder=$!
  sleep 2
  stage tour
  adb shell pkill -INT screenrecord || true
  wait $recorder || true
  sleep 2
  adb pull /sdcard/tour.mp4 "$out/tour.mp4"
fi
pull_shots
if [ -n "${failed:-}" ]; then
  echo "Failed stages:$failed" >&2
  exit 1
fi
echo "PASS device checks"
