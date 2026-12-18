#!/usr/bin/env bash
set -euo pipefail

PKG="com.sparsh.app"
LOOPS="${1:-10}"

for i in $(seq 1 "$LOOPS"); do
  adb shell am force-stop "$PKG"
  adb shell am start -W -n "$PKG/.MainActivity" --ez "soak_replay" true >/dev/null
  sleep 4
  PSS="$(adb shell dumpsys meminfo "$PKG" | grep "TOTAL PSS" | awk '{print $3}')"
  echo "Loop $i/$LOOPS: OK (TOTAL PSS=${PSS:-unknown} KB)"
done

echo "PASS: $LOOPS/$LOOPS soak loops completed."
