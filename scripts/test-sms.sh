#!/usr/bin/env bash
# Sends messages to a running emulator while SmsDeliveryTest listens. Build first: ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
# Usage: scripts/test-sms.sh [emulator-5554]
set -euo pipefail
device=${1:-emulator-5554}
[[ $device == emulator-* ]] || { echo "Emulators only"; exit 1; }
package=io.github.imalpacat.tidepass
guest='【示例机构】访客码:000123, 访客 Wi-Fi 名称:Demo-Guest, 用户名:用户尾号0000的手机号, 本访客码 10 分钟内有效。'
[[ -n $(adb -s "$device" shell getprop gsm.sim.state | tr -d '\r') ]] || { echo "The emulator has no working SIM"; exit 1; }
# Gradle removes both packages when its own tests end.
apks="$(dirname "$0")/../app/build/outputs/apk"
adb -s "$device" install -r -t "$apks/debug/app-debug.apk" > /dev/null
adb -s "$device" install -r -t "$apks/androidTest/debug/app-debug-androidTest.apk" > /dev/null
status=0
for mode in direct consent; do
  adb -s "$device" logcat -c
  adb -s "$device" shell am instrument -w -e sms "$mode" -e class "$package.SmsDeliveryTest" \
    "$package.debug.test/androidx.test.runner.AndroidJUnitRunner" > "/tmp/sms-$mode.txt" &
  for _ in $(seq 1 60); do adb -s "$device" logcat -d -s SmsDeliveryTest | grep -q ready && break; sleep 0.5; done
  adb -s "$device" emu sms send 10690001 '【示例银行】验证码:111111, 请勿泄露' > /dev/null
  adb -s "$device" emu sms send 10690000 "$guest" > /dev/null
  wait $! || true
  grep -q '^OK' "/tmp/sms-$mode.txt" && echo "$mode: ok" || { cat "/tmp/sms-$mode.txt"; status=1; }
done
exit $status
