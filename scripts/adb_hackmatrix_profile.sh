#!/usr/bin/env bash
# scripts/adb_hackmatrix_profile.sh — Captures live Android system vitals & HackMatrix exports over USB/ADB
set -euo pipefail

export PATH="${ANDROID_HOME:-$HOME/Library/Android/sdk}/platform-tools:$PATH"
PKG="com.sparsh.app"

echo "=== Sparsh HackMatrix Host Profiler ==="
adb wait-for-device
MODEL="$(adb shell getprop ro.product.model | tr -d '\r')"
API="$(adb shell getprop ro.build.version.sdk | tr -d '\r')"
echo "Device: $MODEL (Android API $API)"

echo ""
echo "--- UI FrameStats (gfxinfo) ---"
adb shell dumpsys gfxinfo "$PKG" | grep -E "Total frames|Janky frames|50th percentile|90th percentile|95th percentile|99th percentile" || true

echo ""
echo "--- Memory PSS (dumpsys meminfo) ---"
adb shell dumpsys meminfo "$PKG" | grep -E "TOTAL PSS|TOTAL |Native Heap|Dalvik Heap" | head -n 5 || true

echo ""
echo "--- Thermal & Airplane Status ---"
adb shell settings get global airplane_mode_on | awk '{print "airplane_mode_on=" $1}'
adb shell dumpsys thermalservice 2>/dev/null | grep -E "Thermal Status|Temperature" | head -n 8 || true

echo ""
echo "--- Network Egress Check (qtaguid / netstats) ---"
UID="$(adb shell dumpsys package "$PKG" | awk -F= '/userId=/{print $2; exit}' | tr -d '\r ')"
echo "App UID: ${UID:-unknown}"

echo ""
echo "--- Pulling HackMatrix Self-Check Exports (requires debuggable APK) ---"
OUT_DIR="/tmp/sparsh_hackmatrix_pulls"
mkdir -p "$OUT_DIR"
FILES="$(adb shell "run-as $PKG ls files/selfcheck 2>/dev/null" | tr -d '\r' || true)"
if [ -n "$FILES" ]; then
  for f in $FILES; do
    adb exec-out "run-as $PKG cat files/selfcheck/$f" > "$OUT_DIR/$f"
    echo "Pulled $OUT_DIR/$f"
  done
else
  echo "No files in files/selfcheck (or release build running — use 'Share HackMatrix Report JSON' in app UI)."
fi
