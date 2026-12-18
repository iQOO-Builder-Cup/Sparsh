# Sparsh — Member B Implementation Plan (`feat/sensors-replay`)
> **Role:** Hardware Abstraction, Haptics, High-Rate IMU, CSV Trace Replay & Physical Bench Lead
> **Git Branch:** `feat/sensors-replay` (branched from `main`)
> **Hardware Needed:** Physical `arm64-v8a` Android dev phone (Android 10–16, USB/Wireless Debugging ON) + second Android phone running free **Phyphox**
> **Reference Context:** Read this plan alongside `SPARSH_CORE_PRD.md`, `SPARSH_CORE_IMPLEMENTATION_PLAN.md`, and `SPARSH_TECHNICAL_BLUEPRINT.md`.

---

## 1. Scope, Owned Files & Hard Engineering Rules

### 1.1 Strictly Owned Directories
You **ONLY** create and edit files inside:
* `android-app/core-sensors/src/main/kotlin/com/sparsh/sensors/**`
* `test-fixtures/**`
* `android-app/app/src/main/assets/fixtures/**`
* `android-app/app/src/main/kotlin/com/sparsh/app/dev/TraceCollectorScreen.kt`
* `android-app/app/src/main/kotlin/com/sparsh/app/hud/HardwareSelfCheckRunner.kt`
* **Post-`SYNC-1` tuning/test additions only:** `ContactGuardConfig` defaults in `android-app/core-dsp/src/main/kotlin/com/sparsh/dsp/ContactGuard.kt` and `android-app/core-dsp/src/test/kotlin/com/sparsh/dsp/FixtureReplayTest.kt` + `android-app/core-dsp/src/test/resources/fixtures/**`

### 1.2 Forbidden Directories (DO NOT TOUCH)
* **NEVER** create or edit files in `core-vault-pdf/`, `core-ai-edge/`, `app/ui/**`, `ExamLifecycleManager.kt`, `scripts/`, or `core-dsp/src/main/**` (other than tuning `freeAirRatio` & `freeAirMicroMaxG` in `ContactGuardConfig` after `SYNC-1`).

### 1.3 Non-Negotiable Hardware & Architecture Rules
1. **Never use `TYPE_LINEAR_ACCELERATION`:** Android's software low-pass filter on that sensor destroys 130–230 Hz vibration. Always use `TYPE_ACCELEROMETER_UNCALIBRATED` + `TYPE_GYROSCOPE` with `SENSOR_DELAY_FASTEST` (`HIGH_SAMPLING_RATE_SENSORS`).
2. **Zero-GC `onSensorChanged()`:** Never allocate objects, lists, or boxed floats inside `SensorEventListener.onSensorChanged()`. Write primitives directly into pre-allocated arrays.
3. **Earphone-Only Acoustic Masking:** Play pink-noise masking **only** when wired or Bluetooth earphones are connected (`AudioManager.getDevices(GET_DEVICES_OUTPUTS)`). **Never** play masking audio through the phone loudspeaker (it mechanically vibrates the chassis and corrupts IMU readings).
4. **Zero `INTERNET` / `CAMERA` Permissions & Zero Forbidden Claims:** Always run `./scripts/grep_forbidden_claims.sh .` before committing.

---

## 2. Synchronization Gate Check Before Starting

> ### ⛔ HARD STOP — SYNC-0 REQUIRED (DO NOT PROCEED OR STUB)
> Before writing any code in Phase 1, verify that `android-app/core-sensors/build.gradle.kts` and `android-app/settings.gradle.kts` exist on `main`.
>
> **If they are missing:**
> 1. **STOP IMMEDIATELY.** Do **NOT** create your own Gradle root files or `settings.gradle.kts`.
> 2. **Notify the user:** *"SYNC-0 is not complete yet. Please ask Member C (`feat/ui-vault-ai`) to merge Phase 0 (Gradle 5-module skeleton + build gates) into `main`, then run `git fetch origin && git merge origin/main` on `feat/sensors-replay` before resuming."*

Once `SYNC-0` is present, **Phase 1 runs 100% in parallel** with Member A (`feat/core-dsp`) and Member C (`feat/ui-vault-ai`) with **zero dependency on `:core-dsp`**.

---

## 3. Phase-Wise Implementation (`feat/sensors-replay`)

### Phase 1 (Parallel Wave 1) — Standalone Hardware Drivers & Day-1 Physical Trace Capture
**Goal:** Build the hardware drivers that do not yet require `:core-dsp` math types, capture all 7 real physical-phone CSV traces, and validate raw hardware accuracy.

1. **`DeviceCapabilityProfiler.kt`:**
   * Inspects `VibratorManager.defaultVibrator`: `hasAmplitudeControl()`, API $\ge 36$ `areEnvelopeEffectsSupported()` + `getFrequencyProfile()` (checks FOAM $\ge 0.8g$ at 100–120 Hz), resonant frequency.
   * Inspects `SensorManager` `TYPE_ACCELEROMETER_UNCALIBRATED` & `TYPE_GYROSCOPE` `minDelay` ($\mu\text{s} \rightarrow \text{Hz}$).
   * Inspects `ActivityManager.MemoryInfo` (total RAM).
   * Emits capability summary (Tier 1 Full Stack vs. ERM Unsupported Guard).
2. **`HapticActuator.kt`:**
   * **Path A (API $\ge 36$ PWLE):** Drives `110 Hz` via `VibrationEffect.WaveformEnvelopeBuilder` (15 ms ramp-in, hold, 15 ms ramp-out) when FOAM supports $\ge 0.8g$ at 100–120 Hz.
   * **Path B (Resonant Fallback):** Drives native LRA resonance via `VibrationEffect.createWaveform` (1–255 amplitude steps).
   * Exposes `pulse(cmdAmp, durationMs, targetFreqHz)` and `stop()`, returning exact `System.nanoTime()` pulse-on timestamp.
3. **`ImuSource.kt`:**
   * Registers `TYPE_ACCELEROMETER_UNCALIBRATED` and `TYPE_GYROSCOPE` at `SENSOR_DELAY_FASTEST` (`HIGH_SAMPLING_RATE_SENSORS`).
   * Writes `(timestampNs, ax, ay, az, gx, gy, gz)` zero-GC into a primitive callback/sink (ready to point directly at `:core-dsp`'s `ImuRing` after `SYNC-1`).
4. **`AcousticMaskingController.kt`:**
   * Checks `AudioManager.getDevices(GET_DEVICES_OUTPUTS)` for `TYPE_WIRED_HEADSET`, `TYPE_WIRED_HEADPHONES`, `TYPE_USB_HEADSET`, `TYPE_BLUETOOTH_A2DP`, `TYPE_BLE_HEADSET`.
   * Synthesizes soft pink noise into `AudioTrack` **only** when an earphone device is active; hard-blocks loudspeaker output; returns masking state (`EARPHONES_ACTIVE` vs. `UNMASKED_QUIET_ROOM`).
5. **`TraceCollectorScreen.kt` (`SCR-09`):**
   * Standalone Compose diagnostic screen + raw CSV writer (`timestamp_ns,ax,ay,az,gx,gy,gz,cmd_amp,cmd_freq_hz,label`).
   * Plug your physical Android phone via Wireless ADB (`adb pair` / `adb connect`) and record all **7 physical presets**:
     1. `lra_sweep.csv` — Phone held loosely in air or on soft cloth (8-step sweep, no skin contact).
     2. `optimal_touch.csv` — Only one bottom corner lightly touching fingertip/hallux ($0.45 \le r \le 0.94$).
     3. `over_damped.csv` — Phone pressed flat and firmly against skin/table ($r < 0.45$).
     4. `tremor_motion.csv` — Gently shaking/sliding hand during pulses (`MOTION_ARTIFACT`).
     5. `free_air.csv` — Held in free air with no skin touch during pulses ($r > 0.94$).
     6. `romberg_eo.csv` — Standing upright, phone flat against sternum, **eyes open** for 15 s.
     7. `romberg_ec.csv` — Standing beside a wall, phone flat against sternum, **eyes closed** for 15 s.
   * Pull CSVs into `test-fixtures/` and `android-app/app/src/main/assets/fixtures/`.
6. **Raw Hardware Checks (Zero `:core-dsp` Needed):**
   * Run **6-Face `1.00g` IMU Check** ($\pm X, \pm Y, \pm Z$ faces vs. $9.80665\text{ m/s}^2$, verify $< 1\text{–}2\%$ scale error).
   * Run **Dual-Phone Phyphox Linearity** (mechanically couple dev phone to second phone running Phyphox *Acceleration Spectrum* across 5 drive levels `10–100%`, verify $R^2 \ge 0.98$, MAE $< 1.5\text{ dB}$).

---

> ### ⛔ HARD STOP — SYNC-1 REQUIRED (DO NOT STUB `:core-dsp`)
> Phase 2 requires `ImuRing`, `Calibrator`, `ContactGuard`, `SensoryExamSession`, `RombergEngine`, and `ClinicalFusion` from `:core-dsp`.
>
> **Check if `android-app/core-dsp/src/main/kotlin/com/sparsh/dsp/Calibrator.kt` exists on your branch.**
> **If it is missing:**
> 1. **STOP IMMEDIATELY.** Do **NOT** create stub/mock copies of `ImuRing`, `Calibrator`, `ContactGuard`, or `RombergEngine` inside `core-sensors/`.
> 2. **Notify the user:** *"Phase 1 (`feat/sensors-replay`) is complete, and physical Day-1 CSVs are captured. Waiting on SYNC-1: please ask Member A (`feat/core-dsp`) to merge `:core-dsp` into `main`, then run `git fetch origin && git merge origin/main` before starting Phase 2."*

---

### Phase 2 (Parallel Wave 2 — After `SYNC-1`) — Exam Runners, Tuning, CSV Replay & HIL Tests
**Goal:** Connect hardware drivers to `:core-dsp`, tune `ContactGuardConfig` on real traces, implement deterministic CSV replay, and pass all HIL tests.

1. **Wire `ImuSource` → `ImuRing` & Implement `ExamRunners.kt`:**
   * **`CalibrationRunner`:** Runs the 2.2 s 8-step sweep (`FR-01`), calls `Calibrator.analyze()`, measures `actuatorLatencyMs` (first 10 ms block of `cmdAmp = 255` exceeding 50% steady band energy minus `pulse()` timestamp), and handles the **one-time Nyquist alias-edge retry** (`WARN_ALIAS_EDGE`: shift frequency $\pm 20\text{ Hz}$ in envelope mode, or re-register IMU with 25% longer period in legacy mode).
   * **`SensoryExamRunner`:** Runs `SensoryExamSession` (`FR-02`, `FR-03`) with 500 ms pulses, `ContactGuard` auto-pause on `OVER_DAMPED`, `FREE_AIR_NO_CONTACT` banner after 2 consecutive misses, `AcousticMaskingController` earphone check, and 6 s response window.
   * **`RombergRunner`:** Runs **15.0 s Eyes-Open** → chime → **15.0 s Eyes-Closed** (`FR-04`) (plus `15 s EC Quick-Demo`), checking `RombergEngine.deviationFromStartDeg() > 25°` and $> 2.5g$ spike abort in real time, and **immediately unregistering `ImuSource`** on exit.
2. **Tune `ContactGuardConfig` Using Day-1 CSVs (`SP-M2-04`):**
   * Run `Calibrator.analyze` on `lra_sweep.csv`, then extract `r = g_meas / g_ref` and `microG` for every pulse in `free_air.csv` and `optimal_touch.csv`.
   * Keep `freeAirRatio = 0.94f` if $\ge 95\%$ of free-air pulses exceed it and $\le 5\%$ of optimal pulses do; otherwise set `freeAirRatio = 0.5f * (p5_freeAir_r + p95_optimal_r)`.
   * Set `freeAirMicroMaxG = 0.5f * (p95_freeAir_microG + p5_optimal_microG)` if distributions don't overlap; otherwise leave `Float.POSITIVE_INFINITY`.
   * Update defaults in `ContactGuard.kt` and verify `./gradlew :core-dsp:check` still passes.
3. **`AssetFixtureReplay.kt`:**
   * Reads `assets/fixtures/*.csv` and streams real recorded IMU traces (matching nearest `cmd_amp` and rescaling mean-removed signal by `lutAmpToG(cmd) / lutAmpToG(recorded)`) so Replay Mode works deterministically across the full exam (`SOAK-01` & offline demos).
4. **`HardwareSelfCheckRunner.kt`:**
   * Runs a 60-second automated self-check covering: IMU rate ($\ge 350\text{ Hz}$ green / $100\text{–}349\text{ Hz}$ amber / $< 100\text{ Hz}$ red), LRA driver mode + `deadzoneAmpMin` + `fitR2` + `maxG`, `AudioManager` earphone probe, `TrafficStats` (`0 B TX / 0 B RX`), and exports `selfcheck.json`.
5. **Write `FixtureReplayTest.kt` (`RP-HIL-01..07`) in `core-dsp/src/test/`:**
   * Copy `test-fixtures/*.csv` to `core-dsp/src/test/resources/fixtures/`.
   * `RP-HIL-01`: Verify headers & monotonically increasing timestamps on all 7 CSVs.
   * `RP-HIL-02`: Calibrate `lra_sweep.csv`; assert `Outcome.Ok`, strictly increasing LUT, bit-identical across two runs.
   * `RP-HIL-03`: Classify all pulses from `optimal_touch.csv`, `over_damped.csv`, `tremor_motion.csv`, `free_air.csv`; assert $\ge 90\%$ match CSV labels.
   * `RP-HIL-04`: Analyze `romberg_eo.csv` & `romberg_ec.csv`; assert `Outcome.Ok`, $R_{\text{Romberg}} > 1.0$, and PSD bands sum to $100 \pm 0.1\%$.
   * `RP-HIL-07`: Replay fixtures through `ClinicalFusion.evaluate()` twice; assert identical numeric fields and SHA-256 checksum.

**Run Verification Commands:**
```bash
cd android-app
./gradlew :core-dsp:check :core-dsp:slowTest :core-sensors:compileDebugKotlin
cd ..
./scripts/grep_forbidden_claims.sh .
```

> ### 🚀 MERGE ACTION — SYNC-2 (UNBLOCKING FINAL APP INTEGRATION)
> Once `:core-dsp:check`, `:core-dsp:slowTest`, `:core-sensors:compileDebugKotlin`, and `grep_forbidden_claims.sh` pass:
> 1. Push `feat/sensors-replay` and open a Pull Request into `main`.
> 2. **Notify Member C (`feat/ui-vault-ai`) and Member A (`feat/core-dsp`)** that **`SYNC-2` is merged** (`:core-sensors` + real `test-fixtures/` are now on `main`).

---

> ### ⛔ HARD STOP — SYNC-3 REQUIRED (WAIT FOR FINAL APP WIRING)
> Before running final full-app physical checkpoints and 6-row bench validation, wait for Member C (`feat/ui-vault-ai`) to merge `SYNC-3` (wired `AppContainer`, `SCR-01`–`SCR-08`, PDF/QR, and release APK) into `main`.
>
> **If `AppContainer.kt` does not yet wire `ExamRunners` on `main`:**
> Notify the user: *"SYNC-2 is merged. Waiting on SYNC-3 from Member C (`feat/ui-vault-ai`) to complete final app wiring before Phase 3 physical-phone sign-off."*

---

### Phase 3 (After `SYNC-3`) — Final Physical-Phone Checkpoints & 6-Row Bench Validation
Pull `main` (`git fetch origin && git merge origin/main`), install `app-release.apk` on your physical Android phone (and iQOO 16 when available), and complete:

1. **Five Physical-Phone Checkpoints (Airplane Mode ON):**
   * **CP-1:** Hardware gate (`LRA` vs `ERM`), IMU $f_s \ge 400\text{ Hz}$, 6-face `1.00g` $< 2\%$, monotonic 8-step sweep.
   * **CP-2:** Corner touch accepted, flat palm press triggers `OVER_DAMPED` auto-pause, 30 s fingertip demo completes, 0% sham trials visually indistinguishable.
   * **CP-3:** 15 s EO + 15 s EC Romberg yields $R_{\text{Romberg}} > 1.0$, intentional stumble triggers abort, 400 Hz IMU unregisters on exit.
   * **CP-4:** Full intake (IDRS + DNS) → exam → A4 PDF + QR + offline AI/template TTS in Airplane Mode (`0 B TX/RX`); RAM returns `< 250 MB`.
   * **CP-5:** Export `docs/selfcheck_dev_phone.json` via `⚡ HUD → Run 60s Hardware Self-Check`.
2. **ADB Profiling:**
   ```bash
   adb shell dumpsys meminfo com.sparsh.app | grep "TOTAL PSS"
   adb shell dumpsys thermalservice | grep -E "Status|Temperature"
   adb shell dumpsys gfxinfo com.sparsh.app framestats | head -n 25
   adb shell dumpsys batterystats com.sparsh.app | head -n 40
   ```
3. **6-Row Physical Bench Validation (5–10 Volunteers + Phyphox):**
   * **Row 1:** 6-Face `1.00g` IMU Traceability ($< 1\text{–}2\%$).
   * **Row 2:** OEM FOAM Check on API 36+ ($\pm 1.5\text{ dB}$).
   * **Row 3:** Dual-Phone Phyphox Linearity ($R^2 \ge 0.98$, MAE $< 1.5\text{ dB}$).
   * **Row 4:** Test-Retest Repeatability (3 trials × 5–10 volunteers: CV $< 15\%$, ICC $\ge 0.80$, Sham FPR $< 15\%$).
   * **Row 5:** Anatomical Gradient (Fingertip $< 10\text{ V}$ < Hallux $< 15\text{ V}$ < Heel).
   * **Row 6:** Ice-Water Sensory Attenuation (60–90 s ice pack ~20°C → `+5 to +12 dB` shift, recovering to baseline after 5 min).
