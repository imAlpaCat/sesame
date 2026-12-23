#!/usr/bin/env bash
# Fails when an APK asks for a permission that PRIVACY.md does not explain.
set -euo pipefail
aapt=$(ls "${ANDROID_HOME:?}"/build-tools/*/aapt2* | sort -V | tail -1)
allowed='android.permission.(INTERNET|ACCESS_NETWORK_STATE|ACCESS_WIFI_STATE|RECEIVE_BOOT_COMPLETED|POST_NOTIFICATIONS|RECEIVE_SMS|WAKE_LOCK|FOREGROUND_SERVICE|FOREGROUND_SERVICE_SPECIAL_USE)|io\.github\.imalpacat\.sesame(\.[a-z]+)?\.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'
status=0
[ $# -gt 0 ] || { echo "No APK given"; exit 1; }
for apk in "$@"; do
  listed=$("$aapt" dump permissions "$apk" | tr -d '\r')
  while read -r permission; do
    if ! [[ $permission =~ ^($allowed)$ ]]; then
      echo "Unexpected permission in $apk: $permission"
      status=1
    fi
  done < <(sed -n "s/^uses-permission[^:]*: name='\([^']*\)'.*/\1/p" <<< "$listed")
done
[ $status -eq 0 ] && echo "Permissions match PRIVACY.md"
exit $status
