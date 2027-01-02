#!/bin/bash
set -euo pipefail
set +x
cd "$(dirname "$0")/.."
umask 077
if [[ $# != 1 || ! $1 =~ ^[1-9][0-9]{0,9}$ || $1 -gt 2100000000 ]]; then
  echo "Usage: bash scripts/sign-preview.sh VERSION_CODE" >&2
  exit 2
fi
: "${MEOW_PREVIEW_KEYSTORE_B64:?Missing preview keystore}"
: "${MEOW_PREVIEW_PASSWORD:?Missing preview keystore password}"
: "${MEOW_PREVIEW_CERT_SHA256:?Missing public preview certificate fingerprint}"
expected=${MEOW_PREVIEW_CERT_SHA256,,}
[[ $expected =~ ^[0-9a-f]{64}$ ]] || { echo "Invalid certificate fingerprint" >&2; exit 2; }
tools=${BUILD_TOOLS:-$PWD/.tools/android-15}
sign_dir=$(mktemp -d)
trap 'rm -f -- "$sign_dir/preview.p12" "$sign_dir/signed.apk" "$sign_dir/signed.apk.idsig"; rmdir -- "$sign_dir"' EXIT
printf '%s' "$MEOW_PREVIEW_KEYSTORE_B64" | base64 --decode > "$sign_dir/preview.p12"
unset MEOW_PREVIEW_KEYSTORE_B64
"$tools/apksigner" sign --ks "$sign_dir/preview.p12" --ks-type PKCS12 \
  --ks-key-alias preview --ks-pass env:MEOW_PREVIEW_PASSWORD \
  --key-pass env:MEOW_PREVIEW_PASSWORD --v4-signing-enabled false --out "$sign_dir/signed.apk" build/apk/aligned.apk
unset MEOW_PREVIEW_PASSWORD
details=$("$tools/apksigner" verify --verbose --print-certs "$sign_dir/signed.apk")
actual=$(printf '%s\n' "$details" | sed -n 's/^Signer #1 certificate SHA-256 digest: //p')
count=$(printf '%s\n' "$details" | grep -c 'certificate SHA-256 digest:')
[[ $count == 1 && "$actual" == "$expected" ]] || { echo "Preview signer does not match enrolled certificate" >&2; exit 1; }
badging=$("$tools/aapt" dump badging "$sign_dir/signed.apk")
[[ $badging == "package: name='org.meow.ledger.preview' versionCode='$1' "* ]] || { echo "Wrong APK identity or version" >&2; exit 1; }
mkdir -p build/preview
mv -- "$sign_dir/signed.apk" build/preview/MeowLedger-preview.apk
(cd build/preview && sha256sum MeowLedger-preview.apk > SHA256SUMS.txt)
printf 'Signed verified preview APK (certificate SHA-256 %s, versionCode %s)\n' "$actual" "$1"
