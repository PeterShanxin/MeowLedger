#!/bin/bash
set -euo pipefail
set +x
cd "$(dirname "$0")/.."
umask 077
tmp=$(mktemp -d)
trap 'rm -f -- "$tmp/test.p12"; rmdir -- "$tmp"' EXIT
export MEOW_PREVIEW_PASSWORD
MEOW_PREVIEW_PASSWORD=$(python3 -c 'import secrets; print(secrets.token_hex(24))')
keytool -genkeypair -keystore "$tmp/test.p12" -storetype PKCS12 \
  -storepass:env MEOW_PREVIEW_PASSWORD -alias preview -keyalg RSA -keysize 2048 \
  -validity 7 -dname "CN=Disposable preview signing check"
export MEOW_PREVIEW_KEYSTORE_B64
MEOW_PREVIEW_KEYSTORE_B64=$(base64 -w0 "$tmp/test.p12")
export MEOW_PREVIEW_CERT_SHA256
MEOW_PREVIEW_CERT_SHA256=$(keytool -exportcert -keystore "$tmp/test.p12" \
  -storepass:env MEOW_PREVIEW_PASSWORD -alias preview | sha256sum | cut -d' ' -f1)
bash android.sh --unsigned-preview 100
if MEOW_PREVIEW_CERT_SHA256=$(printf '0%.0s' {1..64}) bash scripts/sign-preview.sh 100; then
  echo "Wrong certificate unexpectedly accepted" >&2; exit 1
fi
if bash scripts/sign-preview.sh 101; then
  echo "Wrong version unexpectedly accepted" >&2; exit 1
fi
bash scripts/sign-preview.sh 100
bash android.sh --unsigned-preview 101
bash scripts/sign-preview.sh 101
test -s build/preview/SHA256SUMS.txt
(cd build/preview && sha256sum -c SHA256SUMS.txt)
