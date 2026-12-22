#!/usr/bin/env bash
# Every release must carry the same certificate, or existing users cannot update without losing their data.
set -euo pipefail
expected=$(tr -d '[:space:]' < "$(dirname "$0")/release-certificate.sha256")
signer=$(ls "${ANDROID_HOME:?}"/build-tools/*/apksigner* | grep -v '\.jar$' | sort -V | tail -1)
actual=$("$signer" verify --print-certs "$1" | tr -d '\r' | sed -n 's/.*certificate SHA-256 digest: //p' | head -1)
[ "$actual" = "$expected" ] || { echo "Signed by $actual, expected $expected"; exit 1; }
echo "Signed with the release certificate"
