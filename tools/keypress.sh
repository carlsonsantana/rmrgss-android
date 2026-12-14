#!/usr/bin/env bash
# Press keys on the emulator like a real keyboard (held for HOLD seconds, default 0.15).
# Why: `adb shell input keyevent` (even --longpress) injects DOWN+UP in the same instant,
# and mkxp-z samples key *state* once per frame, so such taps are usually lost. The emulator
# console's `emu event send` doesn't reach the kernel on this AVD. Writing evdev events to
# the emulated keyboard as root does work. Needs `adb root` (google_apis image is fine).
# Usage: tools/keypress.sh DOWN ENTER ESC UP ...      (HOLD=0.3 GAP=0.5 to tune)
set -euo pipefail
ADB="${ADB:-${ANDROID_HOME:-$(dirname "$0")/../android-sdk}/platform-tools/adb}"
HOLD="${HOLD:-0.15}" GAP="${GAP:-0.4}"
declare -A CODE=([UP]=103 [DOWN]=108 [LEFT]=105 [RIGHT]=106 [ENTER]=28 [SPACE]=57
                 [ESC]=1 [D]=32 [Z]=44 [X]=45 [C]=46 [A]=30 [S]=31 [SHIFT]=42 [F12]=88)
[ "$("$ADB" shell id -u | tr -d '\r')" = 0 ] || { "$ADB" root >/dev/null; "$ADB" wait-for-device; }
dev=$("$ADB" shell getevent -pl 2>/dev/null | tr -d '\r' |
      awk '/add device/{d=$4} /name:.*"qwerty2"/{print d}')
[ -n "$dev" ] || { echo "no qwerty2 input device found" >&2; exit 1; }
cmds=""
for k in "$@"; do
  c="${CODE[${k^^}]:-}"; [ -n "$c" ] || { echo "unknown key: $k" >&2; exit 1; }
  cmds+="sendevent $dev 1 $c 1; sendevent $dev 0 0 0; sleep $HOLD; "
  cmds+="sendevent $dev 1 $c 0; sendevent $dev 0 0 0; sleep $GAP; "
done
"$ADB" shell "$cmds"
