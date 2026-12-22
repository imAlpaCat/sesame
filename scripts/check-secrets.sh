#!/usr/bin/env bash
# Looks for things that must never reach a public repository: keys, real phone numbers, private addresses.
# The Android emulator's fixed alias for its host is allowed. Test data uses 138 0000 0000, documentation address ranges (RFC 5737) and *.example names.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
status=0
report() { echo "::error::$1"; echo "$2"; status=1; }
files=$(git ls-files | grep -vE '\.(jar|png|webp)$')

found=$(git ls-files | grep -E '\.(jks|keystore|p12|pem|env)$|keystore\.properties$' || true)
[ -z "$found" ] || report "Key material is tracked" "$found"

found=$(echo "$files" | xargs -d '\n' grep -nE '(^|[^0-9])1[3-9][0-9]{9}([^0-9]|$)' | grep -vE '13800000000|128000|138000000001' || true)
[ -z "$found" ] || report "Looks like a real phone number" "$found"

found=$(echo "$files" | xargs -d '\n' grep -nE '(^|[^0-9.])(10\.[0-9]+|192\.168|172\.(1[6-9]|2[0-9]|3[01]))\.[0-9]+\.[0-9]+' | grep -vE '10\.0\.2\.2:18099' || true)
[ -z "$found" ] || report "Private network address" "$found"

found=$(echo "$files" | xargs -d '\n' grep -nE -- '-----BEGIN [A-Z ]*PRIVATE KEY|gh[pousr]_[A-Za-z0-9]{30,}' | grep -v 'check-secrets.sh' || true)
[ -z "$found" ] || report "Credential" "$found"

[ $status -eq 0 ] && echo "No secrets or personal data found"
exit $status
