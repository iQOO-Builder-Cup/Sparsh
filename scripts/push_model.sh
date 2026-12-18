#!/usr/bin/env bash
set -euo pipefail

MODEL_PATH="${1:-}"
if [ -z "$MODEL_PATH" ] || [ ! -f "$MODEL_PATH" ]; then
  echo "Usage: $0 <path-to-gemma-3n-E2B-it-int4.litertlm>"
  exit 1
fi

DEST_DIR="/sdcard/Android/data/com.sparsh.app/files/models"
BASENAME="$(basename "$MODEL_PATH")"
SHA_FILE="${MODEL_PATH}.sha256"

sha256sum "$MODEL_PATH" | awk '{print $1}' > "$SHA_FILE"
adb shell "mkdir -p $DEST_DIR"
adb push "$MODEL_PATH" "$DEST_DIR/$BASENAME"
adb push "$SHA_FILE" "$DEST_DIR/${BASENAME}.sha256"
echo "PASS: Pushed $BASENAME + SHA-256 sidecar to $DEST_DIR"
