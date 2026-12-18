#!/usr/bin/env bash
# scripts/package_installable.sh — Builds verified Release + Debug APKs and packages SparshAI/dist/
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DIST_DIR="$ROOT/dist"
APP_DIR="$ROOT/android-app"
VERSION_TAG="v2.0.0"

if [ -d "/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home" ]; then
  export JAVA_HOME="/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home"
fi
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$ANDROID_HOME}"
export PATH="${JAVA_HOME:+$JAVA_HOME/bin:}$ANDROID_HOME/platform-tools:$PATH"

echo "[1/4] Verifying clinical copy safety & pure-Kotlin DSP..."
"$ROOT/scripts/grep_forbidden_claims.sh" "$ROOT"
(cd "$APP_DIR" && ./gradlew :core-dsp:check :app:assembleRelease :app:assembleDebug)

REL_APK="$APP_DIR/app/build/outputs/apk/release/app-release.apk"
DBG_APK="$APP_DIR/app/build/outputs/apk/debug/app-debug.apk"

echo "[2/4] Verifying zero-network / zero-camera manifest & <25 MB ceiling..."
"$ROOT/scripts/verify_manifest_no_internet.sh" "$REL_APK"

echo "[3/4] Assembling installable bundle in $DIST_DIR..."
mkdir -p "$DIST_DIR"
cp -f "$REL_APK" "$DIST_DIR/Sparsh-Core-${VERSION_TAG}-release.apk"
cp -f "$DBG_APK" "$DIST_DIR/Sparsh-Core-${VERSION_TAG}-debug.apk"

(cd "$DIST_DIR" && shasum -a 256 "Sparsh-Core-${VERSION_TAG}-release.apk" "Sparsh-Core-${VERSION_TAG}-debug.apk" > SHA256SUMS.txt)

cat > "$DIST_DIR/install_phone.sh" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
export PATH="${ANDROID_HOME:-$HOME/Library/Android/sdk}/platform-tools:$PATH"

APK="${1:-$HERE/Sparsh-Core-v2.0.0-release.apk}"
if [ ! -f "$APK" ]; then
  echo "APK not found: $APK"
  exit 1
fi

echo "Waiting for Android device (USB debugging enabled)..."
adb wait-for-device
adb devices -l
echo "Installing $APK..."
adb install -r -g "$APK"

# Push offline Gemma 3n sidecar if present locally next to bundle or ~/Downloads
MODEL_SRC=""
for cand in "$HERE/gemma-3n-E2B-it-int4.litertlm" "$HOME/Downloads/gemma-3n-E2B-it-int4.litertlm"; do
  if [ -f "$cand" ]; then
    MODEL_SRC="$cand"
    break
  fi
done
if [ -n "$MODEL_SRC" ]; then
  echo "Staging Gemma 3n E2B INT4 sidecar to app-private external storage..."
  DEST="/sdcard/Android/data/com.sparsh.app/files/models"
  adb shell "mkdir -p $DEST"
  adb push "$MODEL_SRC" "$DEST/gemma-3n-E2B-it-int4.litertlm"
fi

echo "Launching Sparsh HW Bench..."
adb shell am start -n "com.sparsh.app/.HardwareBenchLauncher"
echo "Done! App drawer also has two icons: 'Sparsh' and 'Sparsh HW Bench'."
EOF
chmod +x "$DIST_DIR/install_phone.sh"

cat > "$DIST_DIR/INSTALL_PHONE.command" <<'EOF'
#!/usr/bin/env bash
cd "$(dirname "$0")"
./install_phone.sh
echo ""
read -n 1 -s -r -p "Press any key to close..."
EOF
chmod +x "$DIST_DIR/INSTALL_PHONE.command"

cat > "$DIST_DIR/README_INSTALL.md" <<'EOF'
# Sparsh Core — Installable Physical Hardware & HackMatrix Bundle

## Artifacts in this folder
- `Sparsh-Core-v2.0.0-release.apk` — Minified signed APK (< 25 MB, arm64-v8a, Android 10–16 / API 29–36). **Use this for physical phone testing.**
- `Sparsh-Core-v2.0.0-debug.apk` — Debuggable APK for Android Studio Profiler, `adb shell run-as`, Perfetto, and automated soak tests.
- `install_phone.sh` / `INSTALL_PHONE.command` — One-command USB installer (Mac/Linux).
- `SHA256SUMS.txt` — Integrity checksums.

## Option A: Direct Phone Install (No Computer Needed)
1. Copy `Sparsh-Core-v2.0.0-release.apk` to your phone (USB file transfer, Google Drive, or WhatsApp document).
2. Tap the APK on your Android phone and allow **Install unknown apps** if prompted.
3. Open **Sparsh HW Bench** from your app drawer to test all physical sensors (LRA, FOAM 110 Hz, 6-axis IMU, Earphones, 16 kHz Mic, Offline TTS, Volume Keys, Gemma 3n E2B) and run the 9-row **HackMatrix Metrics** suite.

## Option B: 1-Command USB Install from Mac
Enable **Developer Options → USB Debugging** on your Android phone, plug in USB, and run:
```bash
./dist/install_phone.sh
```
(Or double-click `dist/INSTALL_PHONE.command` in Finder.)

## Testing HackMatrix Live While Screening Runs
1. Open **Sparsh HW Bench** (or tap **HW Bench** / **⚡ HUD** inside **Sparsh**).
2. Turn ON **Floating Live HackMatrix Overlay**.
3. Tap **Run Sparsh App w/ Live Overlay →** and run any flow (Intake → Calibration → Sensory → Romberg → Results → PDF). The floating overlay reports real-time UI FPS, P95 frame ms, PSS RAM, memory barrier phase, IMU Hz, thermal headroom, and `TX 0 B` offline verification on every screen.
4. On the **HackMatrix Metrics** tab, tap **Run Full HackMatrix Benchmark** to score `HM-01..HM-09` and share the timestamped JSON/CSV report.
EOF

echo "[4/4] Package ready:"
ls -lh "$DIST_DIR"
cat "$DIST_DIR/SHA256SUMS.txt"
