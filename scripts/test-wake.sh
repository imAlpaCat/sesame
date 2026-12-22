#!/usr/bin/env bash
# Kills the app, turns the emulator's Wi-Fi into a captive network, and checks that the system starts the app
# again, once or twice, not in a loop. The app has to be set up first. Usage: scripts/test-wake.sh [emulator-5554]
set -euo pipefail
device=${1:-emulator-5554}
[[ $device == emulator-* ]] || { echo "Emulators only"; exit 1; }
package=io.github.imalpacat.tidepass.debug
run() { adb -s "$device" shell "$@"; }
python=python3
"$python" -c "" 2> /dev/null || python=python
"$python" - <<'P' &
import http.server
class Gateway(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        self.send_response(302)
        self.send_header("Location", "http://10.0.2.2:18099/login")
        self.send_header("Content-Length", "0")
        self.end_headers()
    def log_message(self, *args): pass
http.server.ThreadingHTTPServer(("127.0.0.1", 18099), Gateway).serve_forever()
P
gateway=$!
sleep 1
kill -0 $gateway || { echo "The gateway did not start"; exit 1; }
restore() {
  kill $gateway 2> /dev/null || true
  for key in http_url https_url fallback_url other_fallback_urls; do run settings delete global captive_portal_$key > /dev/null; done
  run svc wifi disable
  run svc wifi enable
}
trap restore EXIT
run input keyevent HOME
sleep 1
run am kill $package
[ -z "$(run pidof $package || true)" ] || { echo "The app is still running"; exit 1; }
adb -s "$device" logcat -c
for key in http_url fallback_url other_fallback_urls; do run settings put global captive_portal_$key http://10.0.2.2:18099/generate_204; done
run settings put global captive_portal_https_url https://10.0.2.2:18099/generate_204
run svc wifi disable
sleep 2
run svc wifi enable
runs() { adb -s "$device" logcat -d -s 'Tidepass:*' | grep -c 'run: Automatic' || true; }
for _ in $(seq 1 20); do [ "$(runs)" -gt 0 ] && break; sleep 1; done
sleep 12
count=$(runs)
echo "Runs after waking: $count"
[ "$count" -ge 1 ] && [ "$count" -le 4 ]
