#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
umask 077
case "${1:-}" in ""|--with-probe) ;; *) echo "Usage: bash android.sh [--with-probe]" >&2; exit 2;; esac
b=build/apk
tools=${BUILD_TOOLS:-$PWD/.tools/android-15}
sdk=${ANDROID_JAR:-$PWD/.tools/android-35/android.jar}
mkdir -p "$b"/{classes,dex}
find "$b/classes" -name '*.class' -delete
java com.sun.tools.javac.Main -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath "$tools/core-lambda-stubs.jar:$sdk" -d "$b/classes" android/*.java core/*.java
"$tools/d8" --min-api 26 --lib "$sdk" --output "$b/dex" "$b"/classes/paw/*.class
"$tools/aapt" package -f -M android/AndroidManifest.xml -S android/res -A android/assets -I "$sdk" -F "$b/unsigned.apk"
(cd "$b/dex" && zip -q ../unsigned.apk classes.dex)
"$tools/zipalign" -f 4 "$b/unsigned.apk" "$b/aligned.apk"
# Each invocation signs its local test artifacts with a fresh, disposable identity.
sign_dir=$(mktemp -d)
trap 'rm -f -- "$sign_dir/test.p12"; rmdir -- "$sign_dir"' EXIT
export MEOW_TEMP_PASS
MEOW_TEMP_PASS=$(python3 -c 'import secrets; print(secrets.token_hex(24))')
keytool -genkeypair -keystore "$sign_dir/test.p12" -storetype PKCS12 \
  -storepass:env MEOW_TEMP_PASS -alias test -keyalg RSA -keysize 2048 \
  -validity 7 -dname "CN=Disposable MeowLedger Test"
sign_test() {
  "$tools/apksigner" sign --ks "$sign_dir/test.p12" --ks-pass env:MEOW_TEMP_PASS \
    --out "$1" "$2"
  "$tools/apksigner" verify --verbose "$1"
}
sign_test build/MeowLedger-test.apk "$b/aligned.apk"
"$tools/aapt" dump badging build/MeowLedger-test.apk | sed -n '1,12p'
sha256sum build/MeowLedger-test.apk
if [ "${1:-}" = --with-probe ]; then
  q=build/probe
  mkdir -p "$q"/{classes,dex}
  find "$q/classes" -name '*.class' -delete
  java com.sun.tools.javac.Main -encoding UTF-8 -source 8 -target 8 -Xlint:-options \
    -bootclasspath "$tools/core-lambda-stubs.jar:$sdk" -classpath "$b/classes" \
    -d "$q/classes" tests/system/*.java
  "$tools/d8" --lib "$sdk" --classpath "$b/classes" --min-api 26 \
    --output "$q/dex" "$q"/classes/paw/*.class
  "$tools/aapt" package -f -M tests/system/AndroidManifest.xml -I "$sdk" -F "$q/unsigned.apk"
  (cd "$q/dex" && zip -q ../unsigned.apk classes.dex)
  "$tools/zipalign" -f 4 "$q/unsigned.apk" "$q/aligned.apk"
  sign_test build/MeowLedger-probe.apk "$q/aligned.apk"
fi
