#!/usr/bin/env bash
# scripts/verify_manifest_no_internet.sh  (verifies zero INTERNET/ACCESS_NETWORK_STATE/CAMERA and APK size < 25 MB)
set -euo pipefail

APK_PATH="${1:-}"
if [ -z "$APK_PATH" ] || [ ! -f "$APK_PATH" ]; then
  echo "Usage: $0 <path-to-apk>"
  exit 1
fi

SDK_ROOT="${ANDROID_HOME:-}"
if [ -z "$SDK_ROOT" ]; then
  if [ -d "$HOME/Library/Android/sdk" ]; then
    SDK_ROOT="$HOME/Library/Android/sdk"
  else
    SDK_ROOT="$HOME/Android/Sdk"
  fi
fi

AAPT2="$(find "$SDK_ROOT/build-tools" -name aapt2 2>/dev/null | sort -V | tail -n 1 || true)"
if [ -z "$AAPT2" ]; then
  echo "ERROR: aapt2 not found under $SDK_ROOT/build-tools. Set ANDROID_HOME."
  exit 1
fi

PERMS="$("$AAPT2" dump permissions "$APK_PATH")"
echo "$PERMS"

for forbidden in "android.permission.INTERNET" "android.permission.ACCESS_NETWORK_STATE" "android.permission.ACCESS_WIFI_STATE" "android.permission.CAMERA"; do
  if echo "$PERMS" | grep -q "$forbidden"; then
    echo "FAIL: forbidden permission $forbidden found in APK!"
    exit 1
  fi
done

SIZE_BYTES="$(wc -c < "$APK_PATH" | tr -d ' ')"
MAX_BYTES=26214400
echo "APK size: $SIZE_BYTES bytes (release limit $MAX_BYTES bytes / 25 MB)"
if [[ "$APK_PATH" != *debug* ]] && [ "$SIZE_BYTES" -ge "$MAX_BYTES" ]; then
  echo "FAIL: Release APK exceeds 25 MB limit!"
  exit 1
fi

echo "PASS: zero INTERNET, ACCESS_NETWORK_STATE, ACCESS_WIFI_STATE, or CAMERA permissions in APK."
