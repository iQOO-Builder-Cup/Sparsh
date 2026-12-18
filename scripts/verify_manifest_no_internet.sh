#!/usr/bin/env bash
set -euo pipefail

APK_PATH="${1:-}"
if [ -z "$APK_PATH" ] || [ ! -f "$APK_PATH" ]; then
  echo "Usage: $0 <path-to-apk>"
  exit 1
fi

AAPT2="$(find "${ANDROID_HOME:-$HOME/Android/Sdk}/build-tools" -name aapt2 2>/dev/null | sort -V | tail -n 1 || true)"
if [ -z "$AAPT2" ]; then
  echo "ERROR: aapt2 not found. Set ANDROID_HOME."
  exit 1
fi

PERMS="$("$AAPT2" dump permissions "$APK_PATH")"
echo "$PERMS"

for forbidden in "android.permission.INTERNET" "android.permission.ACCESS_NETWORK_STATE" "android.permission.CAMERA"; do
  if echo "$PERMS" | grep -q "$forbidden"; then
    echo "FAIL: forbidden permission $forbidden found in APK!"
    exit 1
  fi
done

echo "PASS: zero INTERNET, ACCESS_NETWORK_STATE, or CAMERA permissions in APK."
