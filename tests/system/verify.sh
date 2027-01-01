#!/bin/bash
# Run only with a new, empty API 28 disposable AVD. No uninstall or data clearing.
set -euo pipefail
cd "$(dirname "$0")/../.."
[[ ${ANDROID_SERIAL:-} =~ ^emulator-[0-9]+$ ]] || exit 2
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
test "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1
packages=$(adb shell pm list packages)
if [[ -z $packages || "$packages" = *org.meow.pocket.preview* ]]; then
  echo "Use an empty disposable emulator." >&2
  exit 2
fi
timeout 400 adb install build/MeowLedger-test.apk
timeout 300 adb install build/MeowLedger-probe.apk
for stage in test restart; do
  if [ "$stage" = restart ]; then adb shell am force-stop org.meow.pocket.preview; fi
  timeout 600 adb shell am instrument -w -r -e stage "$stage" \
    org.meow.pocket.preview.qa/paw.Probe | tee "build/probe/$stage.out"
  grep -Fq "line=DONE $stage" "build/probe/$stage.out"
done
