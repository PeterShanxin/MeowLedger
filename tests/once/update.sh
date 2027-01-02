#!/bin/bash
# Invented entries only. Seeds the previous release, hands its data to the real signed package, then updates it.
set -euo pipefail
cd "$(dirname "$0")/../.."
seed=org.meow.pocket.preview
app=org.meow.ledger.preview
old=build/signed/old/MeowLedger-preview.apk
new=build/signed/new/MeowLedger-preview.apk
tools=$PWD/.tools/android-15
out=build/update; mkdir -p "$out"
for apk in "$old" "$new"; do
  "$tools/aapt" dump badging "$apk" | sed -n '1p'
  "$tools/apksigner" verify --print-certs "$apk" | sed -n 's/^Signer #1 certificate SHA-256 digest: //p' | tee -a "$out/certs"
done
[ "$(sort -u "$out/certs" | wc -l)" = 1 ] && echo "PASS both packages carry the same signature"

dir=$(mktemp -d)
export P; P=$(python3 -c 'import secrets; print(secrets.token_hex(24))')
keytool -genkeypair -keystore "$dir/t.p12" -storetype PKCS12 -storepass:env P -alias test -keyalg RSA -keysize 2048 \
  -validity 7 -dname "CN=Disposable MeowLedger Test" 2>/dev/null
"$tools/apksigner" sign --ks "$dir/t.p12" --ks-pass env:P --out "$out/base.apk" build/previous/build/apk/aligned.apk
"$tools/apksigner" sign --ks "$dir/t.p12" --ks-pass env:P --out "$out/probe.apk" build/probe/aligned.apk
rm -rf -- "$dir"
for i in $(seq 10); do
  adb root >/dev/null 2>&1 || true
  timeout 60 adb wait-for-device
  [ "$(adb shell id -u 2>/dev/null | tr -d '\r')" = 0 ] && break
  sleep 3
done
adb install "$out/probe.apk"; adb install "$out/base.apk"
adb shell am instrument -w -r -e stage seed -e folder seed "$seed.qa/paw.Probe" | tr -d '\r' > "$out/seed.out"
grep -q "line=DONE seed" "$out/seed.out" || { cat "$out/seed.out"; exit 1; }
adb shell am force-stop $seed

adb install "$old"
open() {
  adb shell am force-stop $app
  adb shell am start -W -n $app/paw.Main | grep Status
  sleep 6
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null
  adb pull /sdcard/ui.xml "$out/$1.xml" >/dev/null
  adb exec-out screencap -p > "$out/$1.png"
}
save() {
  adb shell am force-stop $app; sleep 1
  mkdir -p "$out/$1"
  adb pull /data/data/$app/databases "$out/$1/" >/dev/null
  adb pull /data/data/$app/shared_prefs "$out/$1/" >/dev/null
  adb shell dumpsys package $app | grep -E 'versionCode|firstInstallTime|lastUpdateTime' | sort -u | tr -d '\r' | tee "$out/$1/package"
}
open empty
adb shell am force-stop $app
user=$(adb shell stat -c %U /data/data/$app | tr -d '\r')
adb shell "rm -rf /data/data/$app/databases /data/data/$app/shared_prefs
cp -r /data/data/$seed/databases /data/data/$seed/shared_prefs /data/data/$app/
chown -R $user:$user /data/data/$app/databases /data/data/$app/shared_prefs
restorecon -R /data/data/$app"
adb uninstall $seed.qa; adb uninstall $seed
echo "== the package Peter has, with the invented book"
open old; save old
echo "== updated in place"
adb install -r "$new"
open new
python3 tests/once/compare.py tap "$out/new.xml" 账户 Wallets Accounts > "$out/tap" && adb shell input tap $(cat "$out/tap")
sleep 2
adb shell uiautomator dump /sdcard/ui.xml >/dev/null; adb pull /sdcard/ui.xml "$out/wallets.xml" >/dev/null
adb exec-out screencap -p > "$out/wallets.png"
save new
python3 tests/once/compare.py check "$out"
