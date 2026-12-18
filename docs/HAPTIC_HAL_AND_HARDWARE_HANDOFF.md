# Sparsh Core — Hardware Findings, X+Z Motor Physics & Multi-Path Haptic HAL Handoff

> **Target Repo:** `/Users/ashum9/Downloads/openssf/SparshAI` (`main`)
> **Audience:** Sensors / Haptics & Android Engineering Teammates (Vaibhav & Hardware Team) → reporting back to `ashum9`
> **Baseline Commit:** `d770b49` (`Sparsh-Core-v2.0.0-release.apk`)
> **Purpose:** Explain why our real-device tests failed across Realme & Nothing while passing PRD/emulator tests, why the **iQOO 16 X+Z dual-axis motor** is uniquely suited to Sparsh, and exactly how to build our **Multi-Path Haptic Abstraction Layer + IMU Verification Gate** so Sparsh is bulletproof on the iQOO 16 and honest on every Android phone.

---

## 1. What Actually Happened on Our 3 Real Android Phones

We installed `dist/Sparsh-Core-v2.0.0-release.apk` on three physical Android phones and ran **Hardware Bench** + **HackMatrix**. Here is the exact observed telemetry:

| Device | SoC / OS | Physical Motor (Hardware Spec) | Android HAL Probe (`DeviceCapabilityProfiler`) | IMU Max Rate | Observed Result |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **OnePlus CPH2569** | SM7325 · Android 15 (API 35) | X-axis LRA | `vib=true · amp=true · env=false` | 500 Hz Accel / 500 Hz Gyro | `FULL_STACK` (`LEGACY_AMP_CONTROL`). `HM-04` **PASSED** (`173.9 Hz · dz=20 · 40ms · R²=0.715`), **but** `A20` vs `A255` felt perceptually compressed to the finger, and `ContactGuard` (`freeAirRatio=0.94f`) gave false `"Phone may not be touching skin"` warnings on very light corner touch. |
| **realme RMX3990** *(realme 13 Pro 5G)* | SM7435 · Android 16 (API 36) | **X-axis LRA** *(NOT ERM!)* | `vib=true · amp=false · env=false` (`f0=NaN`, `FOAM=NaN`) | 400 Hz Accel / 400 Hz Gyro | Triggered `ERM_UNSUPPORTED_GUARD` (`LRA Driver Mode: UNSUPPORTED`). Motor cannot scale via `createOneShot`. |
| **Nothing Phone (3a)** | Android 15/16 (120 Hz) | **X-axis LRA** *(NOT ERM!)* | `vib=true · amp=false · env=false` | High-rate | Triggered `ERM_UNSUPPORTED_GUARD` (`UNSUPPORTED`). Tapping `A80` / `A255` in Bench gave zero vibration (intentionally blocked by `RealHapticActuator.kt`). |

### The Biggest Plot Twist We Uncovered
1. **Both `realme RMX3990` and `Nothing Phone (3a)` physically HAVE X-axis linear motors (LRAs) inside!**
2. **Android OS version (`API 36`) does NOT guarantee haptics API support.** Even on Android 16 (`RMX3990`), Realme UI's vendor Vibrator HAL returns `hasAmplitudeControl() == false` and `areEnvelopeEffectsSupported() == false` to standard third-party apps because the OEM never wired its vendor LRA driver to AOSP `IVibrator::CAP_AMPLITUDE_CONTROL` (keeping rich haptics behind proprietary OEM/RichTap system layers).
3. **Why "PRD tests passed" before real-device testing:**
   * The Android 16 emulator (`sparsh_api36`) simulates `amp=true` and `env=true` (`110 Hz = 1.66 g`).
   * Showing `ERM_UNSUPPORTED_GUARD` on `amp=false` phones is actually a **mandatory safety requirement** in `docs/SPARSH_CORE_PRD.md` (line 238) so Sparsh never fabricates fake neuropathy thresholds on a fixed-intensity motor.
4. **Why a phone that plays the same strength every time CANNOT be a biothesiometer:**
   * A real hospital biothesiometer holds **frequency fixed** (~100–128 Hz) and smoothly varies **vibration amplitude (intensity)** from sub-micron (barely perceptible) to high amplitude (severe neuropathy).
   * Android's official docs confirm: when `hasAmplitudeControl() == false`, passing any non-zero amplitude (`1..255`) into `VibrationEffect.createOneShot()` or `createWaveform()` is clamped to **100% ON (binary ON/OFF)**. You physically cannot run a 40-level QUEST+ staircase on a binary ON/OFF driver.

### 4 Real Codebase Bugs / Gaps Caught by Our Physical Tests
Before building the new HAL, log these exact bugs we spotted in our current `HEAD` (`d770b49`):

| # | Bug / Gap | Exact File & Lines | Impact | Required Fix |
| :-: | :--- | :--- | :--- | :--- |
| **B1** | **PRD violation on `amp=false` phones:** `HomeScreen.kt` sets `enabled = !showErmBanner` on **both** `Start 90s Full Screening` and `30s Fingertip Stage Demo`. | `app/.../ui/home/HomeScreen.kt` (L255–275) & `SparshNavHost.kt` (L189–207) | Completely locks out `realme RMX3990` & `Nothing (3a)` unless Replay Mode is enabled—contradicting `SPARSH_CORE_PRD.md` line 238 (*"Disables SVPT at launch; keeps IDRS + Romberg Balance active"*). | Keep only SVPT (`30s Fingertip Stage Demo` + Calibration/Sensory steps) disabled; allow **`Start Balance + IDRS Screening`** to run live Intake → Romberg Balance → Results/PDF directly. |
| **B2** | **HUD text collision on narrower screens:** `HudMetricRow` uses `Arrangement.SpaceBetween` with unweighted `Text`s. | `app/.../hud/TelemetryHudSheet.kt` (L216–225) | On `realme RMX3990`, labels and values collide (`Deadzone / Peak Hz / Latency0 / 0.0 Hz`, `UI FPS / P95 / Jank55.0 / 60 Hz`, `Co-Pilot Backend / TTFT / SpeedNONE`). | Add `Modifier.weight(1f)` + `spacedBy(8.dp)` + right-aligned value text. |
| **B3** | **Missing `VibrationAttributes` on API 33+:** `RealHapticActuator.pulse()` calls `vib.vibrate(effect)` with no `VibrationAttributes`. | `core-sensors/.../HapticActuator.kt` (L160, L169) | Android defaults to `USAGE_UNKNOWN`, letting OEMs (especially OxygenOS/ColorOS O-Haptics) apply dynamic compression or user-slider dampening—likely contributing to OnePlus CPH2569's compressed `A20`–`A255` feel. | Pass explicit `VibrationAttributes` (`USAGE_ACCESSIBILITY` / `USAGE_HARDWARE_FEEDBACK`) on API 33+ and benchmark raw IMU dynamic range across usages on OnePlus. |
| **B4** | **Silent Flat-Actuator Trap in `Calibrator.kt`:** `pavaStrict(lutG, 1e-6f)` forces strict monotonicity even if a broken HAL outputs constant `g_rms` at all 7 levels (`rawG = [0, 0.30, 0.30, ...]`). | `core-dsp/.../Calibrator.kt` (L258–292) | `Calibrator` sets `WARN_LOW_LINEARITY` but still returns `Outcome.Ok`! If an OEM lies (`amp=true` but fixed output), QUEST+ would run on a flat motor. | Add an explicit **Dynamic Range Ratio Gate** (`DR = g_255 / g_deadzone`): reject with `CAL_FLAT_ACTUATOR` if `DR < 1.8x` (`< 5 dB`), and warn `WARN_COMPRESSED_RANGE` if `DR < 3.5x` (`< 11 dB`). |

---

## 2. Physics & Biomechanics: Why iQOO 16's X+Z Dual-Axis Motor (`091640`) Beats iPhone 14 Pro Max for Sparsh

Prior peer-reviewed smartphone neuropathy research (Adenekan et al., Stanford University — *IEEE Trans. Haptics* 2024; *JDST* 2026) validated Smartphone Vibration Perception Threshold (SVPT) on an **iPhone 14 Pro Max** using Apple Core Haptics at a fixed **80 Hz** while stepping intensity (`0.0–1.0`).

Here is why the **iQOO 16's `091640` Warhammer Max X+Z Dual-Axis LRA (576 mm³)** (carried over from the iQOO 15) is a **genuine biomechanical upgrade** over both iPhone 14 Pro Max and standard single-axis Android flagships—and what remains unverified until we hold the phone.

### A. Skin Biomechanics: Normal Indentation (Z-Axis) vs. Tangential Shear (X-Axis)
Diabetic peripheral neuropathy primarily damages large myelinated A$\beta$ nerve fibers feeding **Pacinian Corpuscles (RA II mechanoreceptors)** deep in the dermis and subcutaneous pad of the big toe (hallux):
* **Pacinian Corpuscles are compressive high-pass filters (peak sensitivity 60–400 Hz, lowest threshold ~200–250 Hz):** Their onion-like concentric fluid lamellae deform and fire `Piezo2` channels with **sub-micron sensitivity (`< 0.1–1 μm`)** when driven by **normal indentation (perpendicular vertical compression straight into the skin)**—which is the exact mechanical axis of a clinical hospital biothesiometer probe.
* **Tangential shear (side-to-side X-axis motion) couples poorly to Pacinian Corpuscles:** Lateral sliding dissipates across dermal collagen fibers and primarily recruits superficial Meissner corpuscles and Ruffini stretch endings instead of deep Pacinian receptors.

### B. Head-to-Head Comparison

| Dimension | Hospital Biothesiometer (₹15k–₹80k) | iPhone 14 Pro Max (Stanford SVPT Study) | Standard Android Flagship (Pixel / OnePlus / Galaxy) | **iQOO 16 (`091640` Warhammer Max)** |
| :--- | :--- | :--- | :--- | :--- |
| **Actuator Type** | Calibrated electromagnetic probe | Single-axis **X-axis** Taptic Engine LRA | Single-axis **X-axis** LRA (`0809` or `0916`) | **Dual-axis X + Z** single-module LRA (`091640`, **576 mm³**) |
| **Motion Direction vs. Toe** | **Perpendicular (Z / normal indentation)** into toe pad | Lateral (**X-axis shear**) — user must rest finger/toe flat on screen or angle edge | Lateral (**X-axis shear**) — needs awkward corner-touch posture to avoid damping | **Z-axis (front-to-back normal indentation) + X-axis** — delivers perpendicular energy straight into the toe pad even in **Floor-Rest Home Mode**! |
| **Frequency Behavior** | Fixed 100 Hz or 120 Hz | Core Haptics: tunable (~80 Hz used in study, resonant ~110–130 Hz) | Resonant ~130–200 Hz (or 110 Hz if API 36 FOAM supported) | Dual-axis LRA tuned in Pacinian band (~130–170 Hz resonant; 110 Hz if API 36/37 FOAM exposed) |
| **Dynamic Range / Ceiling** | 0–50 V (~0.05 to >25 μm) | Clean low end, moderate ceiling; **no closed-loop IMU coupling guard** in study | Variable; mid-range HALs often compress or lack `amp=true` | **576 mm³ cavity** = high peak G-force (avoids early ceiling effect on severe neuropathy) + crisp LRA braking for clean 500 ms pulses & silent sham trials |
| **Software Haptics API** | Direct analog dial | **iPhone's one big advantage:** Unified Core Haptics (`hapticIntensity` 0–1) on every iPhone | Fragmented OEM HALs (`amp=false` on Realme/Nothing!) | **Unverified until unboxing:** Hardware is confirmed elite; OriginOS HAL API exposure (`FOAM` / `amp` / `Audio-Haptic` / `vibratorIds`) **must be probed on Day 1** |

### C. Honest Positioning Takeaway for Judges
* **Hardware edge (confirmed):** iQOO 16 is the **only mainstream flagship** pairing a **576 mm³ X+Z dual-axis LRA** (matching a clinical probe's perpendicular Z-indentation!) with a **high-rate 400–500 Hz+ IMU** and **Snapdragon 8 Elite Gen 6**.
* **Software edge (our engineering moat):** Stanford only built SVPT on iPhone because Apple hides hardware fragmentation behind Core Haptics. Making closed-loop SVPT work across fragmented Android OEMs requires **Sparsh's closed-loop IMU auto-calibration + Multi-Path Haptic Abstraction Layer**—which is a far deeper systems-engineering contribution.
* **What NOT to claim:** Never claim iQOO 16 is a "validated clinical biothesiometer" or claim we tested FOAM on iQOO 16 until we run our 60-second probe on the physical finale unit.

---

## 3. Hard Android OS Boundaries & SDK Gotchas (Verified Research)

Before writing a single line of HAL code, every teammate MUST know these verified Android limits so nobody wastes hours on dead ends:

1. **No Kernel / Driver IC Bypass (SELinux):** An unrooted APK **cannot** open `/sys/class/leds/vibrator`, `/dev/awinic_haptic`, or I2C driver registers. Every haptic command MUST travel through a sanctioned Android framework API.
2. **`AudioFormat.CHANNEL_OUT_HAPTIC_A` / `CHANNEL_OUT_HAPTIC_B` are `@hide` in Android Java SDK!**
   * Do **NOT** try to reference `AudioFormat.CHANNEL_OUT_HAPTIC_A` in Kotlin `AudioTrack` code—it will not compile against the public Android SDK.
   * **The 100% PUBLIC SDK way to use Audio-Coupled Haptics (API 29+)** is **`MediaPlayer`** playing a 3-channel (or 4-channel) `.ogg` Vorbis stream tagged with the Vorbis comment **`ANDROID_HAPTIC=1`** (or `ANDROID_HAPTIC=2`), where Channels 1 & 2 (Left/Right speaker audio) are **all zeros (digital silence)** and Channel 3 carries the **raw 110 Hz / 128 Hz sine wave**, configured with:
     ```kotlin
     AudioAttributes.Builder()
         .setUsage(AudioAttributes.USAGE_MEDIA)
         .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
         .setHapticChannelsMuted(false) // requires android.permission.VIBRATE (already in manifest)
         .build()
     ```
   * *Note on `MediaPlayer.setVolume()`*: Never set volume to `0.0f` (some OEM audio HALs suppress haptic channel routing when audio volume is `0.0f`). Keep `setVolume(1.0f, 1.0f)` while encoding **digital silence (`0x0000`)** into audio L/R channels and baking exact amplitude levels into the haptic channel of tiny `.ogg` assets (or generated buffers).
3. **Do NOT use `HapticGenerator` (API 31+) for SVPT:**
   * `HapticGenerator` synthesizes haptics from the *audible* audio stream. If the audio stream is silent, `HapticGenerator` outputs zero vibration; if the audio stream is audible, the phone speaker plays a loud 110 Hz tone, which **violates Sparsh's anti-acoustic-cue clinical safety rule** (patients hear the beep instead of feeling the toe vibration).
4. **Do NOT depend on AAC RichTap SDK for the Hackathon:**
   * Although Vivo/iQOO are RichTap partners, RichTap is a closed enterprise SDK (not on Maven Central; requires partner portal approval + OEM `.he` assets). Native Android APIs (`FOAM`, `AOSP Amplitude`, `MediaPlayer ANDROID_HAPTIC`, `Composition`) are zero-dependency, offline, and under our full control.
5. **Do NOT add an External USB/Bluetooth Actuator:**
   * Our core hackathon differentiator and 15/100 Phone Readiness score depend on **₹0 extra hardware, 100% phone silicon**. (An external calibrated actuator is only a post-hackathon clinical-product note, never part of Sparsh Core MVP.)

---

## 4. Architecture: The 5-Path Haptic Abstraction Layer (`SparshHapticHal` v2)

Right now, `RealHapticActuator.kt` only checks **2 doors** (`API 36 WaveformEnvelopeBuilder` → `AOSP hasAmplitudeControl()`). We are upgrading it into a **5-Path Cascading Abstraction Layer** backed by a single ironclad rule:

> **Rule #1: Never trust OEM boolean flags alone. Every haptic pathway must prove real, monotonic, wide-dynamic-range physical amplitude scaling on the phone's own 400–500 Hz IMU.**

### A. Capability Waterfall & Fallback Order

```
                    ┌──────────────────────────────────────────┐
                    │      SparshHapticProbe (Runtime)         │
                    │  Probes VibratorManager.vibratorIds,     │
                    │  FOAM, AOSP Amp, AudioHaptic, Primitives │
                    └────────────────────┬─────────────────────┘
                                         │
        ┌────────────────────────────────▼────────────────────────────────┐
        │ PATH 1A (GOLD): API 36+ WaveformEnvelopeBuilder (FOAM)          │
        │  • areEnvelopeEffectsSupported() && frequencyProfile != null    │
        │  • Exact 110 Hz (if FOAM >= 0.8g) or resonant f0 + float amp    │
        ├─────────────────────────────────────────────────────────────────┤
        │ PATH 1B (GOLD-FALLBACK): API 36+ BasicEnvelopeBuilder           │
        │  • areEnvelopeEffectsSupported() == true, even if 110Hz FOAM    │
        │    missing. Fixed sharpness + intensity 0.05f..1.0f             │
        │  • Constraint: MUST start & end at intensity 0.0f               │
        ├─────────────────────────────────────────────────────────────────┤
        │ PATH 2 (SILVER): AOSP Amplitude Control + VibrationAttributes   │
        │  • vibrator.hasAmplitudeControl() == true                       │
        │  • createOneShot(500, 1..255) w/ USAGE_ACCESSIBILITY (API 33+)  │
        │  • Probes all VibratorManager.vibratorIds (dual-actuator ready) │
        ├─────────────────────────────────────────────────────────────────┤
        │ PATH 3 (HIDDEN GEM): Audio-Coupled Silent-Audio OGG Haptics     │
        │  • AudioManager.isHapticPlaybackSupported() == true (API 29+)   │
        │  • MediaPlayer + ANDROID_HAPTIC=1 OGG (silent L/R + 110Hz Ch3)  │
        │  • Pure 110 Hz sine + discrete amplitude steps! Zero speaker!   │
        ├─────────────────────────────────────────────────────────────────┤
        │ PATH 4 (CONDITIONAL): Composition Scaled Primitives (API 30+)   │
        │  • areAllPrimitivesSupported(PRIMITIVE_LOW_TICK / TICK / SPIN)  │
        │  • Chained addPrimitive(id, scale=0.05..1.0f, delayMs=0)        │
        │  • ONLY enabled if IMU sweep proves scale isn't clamped to 1.0  │
        ├─────────────────────────────────────────────────────────────────┤
        │ PATH 5 (BENCH DIAGNOSTIC ONLY — NOT CLINICAL SVPT):             │
        │  • Micro-PWM duty-cycle createWaveform(timings, -1)             │
        │  • Tests if rapid ON/OFF bursts vary IMU g_rms on amp=false LRA │
        │  • Adds 25–50 Hz Meissner flutter -> NEVER used for clinical    │
        │    SVPT unless labeled EXPERIMENTAL_PWM_DIAGNOSTIC in Bench     │
        ├─────────────────────────────────────────────────────────────────┤
        │ FALLBACK (HONEST GUARD): ERM_UNSUPPORTED_GUARD                  │
        │  • Zero paths pass IMU Dynamic Range Gate (DR >= 1.8x, R²>=0.7) │
        │  • Disables SVPT cleanly; keeps IDRS + Romberg + PDF LIVE!      │
        └─────────────────────────────────────────────────────────────────┘
```

### B. The Closed-Loop IMU Verification Gate (Required for Every Path)
When probing any path (1A, 1B, 2, 3, 4, or diagnostic 5) via the 8-step sweep (`cmdAmp = [0, 20, 45, 80, 120, 165, 210, 255]`):

| Metric | Formula | Pass Threshold (Clinical SVPT) | Failure Action |
| :--- | :--- | :--- | :--- |
| **Peak Output** | `g_max = rawG[7]` (noise-subtracted) | `>= 0.05 g` | Reject (`CAL_WEAK_ACTUATOR`) |
| **Dynamic Range Ratio (NEW)** | `DR = rawG[7] / rawG[deadzoneIdx]` (`20*log10(DR)` dB) | **Optimal:** `>= 3.5x` (`>= 11 dB`)<br>**Minimum:** `>= 1.8x` (`>= 5 dB`) | If `< 1.8x` → **Reject (`CAL_FLAT_ACTUATOR`)** (prevents `pavaStrict` from hiding a fixed-intensity motor!)<br>If `1.8x..3.5x` → Allow with `WARN_COMPRESSED_RANGE` |
| **Linearity / Monotonicity** | `fitR2` + Spearman rank correlation $\rho$ | `fitR2 >= 0.85` (warn if `< 0.90`; reject if `< 0.50` or $\rho < 0.75$) | Fall through to next path in waterfall |
| **Frequency Stability** | Peak FFT bin $f^*$ across slots 3..7 | `|f*(slot) - f*(7)| <= 5 Hz` | Ensures amplitude scaling, not pitch/modulation drift |
| **Zero Acoustic Leak (Path 3)** | Mic RMS during silent-L/R OGG pulse | No speaker tone leak | Reject Path 3 if audible speaker bleed occurs |

---

## 5. Exact Codebase Blueprint & Tickets for the Team

Keep all changes strictly inside the **5-module Pure-Kotlin architecture** (`:core-dsp`, `:core-sensors`, `:core-vault-pdf`, `:core-ai-edge`, `:app`).

### Rules That Must NEVER Be Broken
* `:core-dsp` MUST have **ZERO** `android.*`, `androidx.*`, or `kotlinx.coroutines.*` imports.
* **ZERO** heap allocations inside `onSensorChanged`, `ContactGuard`, `QuestPlusEngine`, or `RombergEngine`.
* `AndroidManifest.xml` MUST have **ZERO** `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, or `CAMERA` permissions.
* Release APK MUST remain `< 25 MB` (`26,214,400` bytes).
* Zero forbidden clinical claims (`./scripts/grep_forbidden_claims.sh .` must exit `0`).
* Git commits: all lowercase, 4–5 words max, no prefixes or tags (e.g. `add multipath haptic probe bench`).

---

### Workstream 1 — Immediate Bug Fixes & DSP Guardrails (Day 1 AM · ~2 hours)

| Ticket | Files | Exact Engineering Change | Verification |
| :--- | :--- | :--- | :--- |
| **HAL-01** | `core-dsp/.../model/Models.kt`<br>`core-dsp/.../Calibrator.kt` | 1. Extend `LraDriverMode` with `API_36_BASIC_ENVELOPE`, `AUDIO_HAPTIC_OGG`, `COMPOSITION_PRIMITIVES`.<br>2. Add `WARN_COMPRESSED_RANGE = 1 shl 4` to `ClinicalConstants` and `dynamicRangeDb: Float = 0f` to `CalibrationProfile` (default `0f` preserves Room/JSON backwards compatibility!).<br>3. In `Calibrator.buildProfileFromRaw()`, compute `dr = rawG[7] / max(rawG[deadzoneIdx], 1e-6f)` and `drDb = 20*log10(dr)`. If `deadzoneIdx < 7 && dr < 1.8f`, return `Outcome.Unavailable("CAL_FLAT_ACTUATOR")`. If `dr < 3.5f`, set `WARN_COMPRESSED_RANGE`. | Add unit tests in `CalibratorAndFftTest.kt`: flat `[0, 0.3, 0.3, ..., 0.3]` MUST return `CAL_FLAT_ACTUATOR`; normal ramp passes with `drDb >= 11 dB`. |
| **HAL-02** | `app/.../ui/home/HomeScreen.kt`<br>`app/.../ui/SparshNavHost.kt`<br>`app/.../res/values*/strings.xml` | Fix PRD line 238 violation: when `showErmBanner == true`, keep `30s Fingertip Stage Demo` disabled, change primary button label to **"Start Balance + IDRS Screening (SVPT Disabled)"** (`enabled = activeProfile != null`), and in `SparshNavHost.kt` route `IntakeScreen` → `Routes.ROMBERG` directly when `!replayMode && capabilities.deviceTier == DeviceTier.ERM_UNSUPPORTED_GUARD` (skipping Calibration & Sensory so `SensoryExamResult.incomplete` is recorded cleanly). | Manual verify on `realme RMX3990` & `Nothing (3a)`: full Intake → Romberg → Results → PDF works on live IMU with Replay Mode OFF! |
| **HAL-03** | `app/.../hud/TelemetryHudSheet.kt` | Fix `HudMetricRow` (L216–225): use `Arrangement.spacedBy(8.dp)`, give label `Modifier.weight(0.48f)` and value `Modifier.weight(0.52f)` with `textAlign = TextAlign.End`. | Visual check on `realme RMX3990` (`60 Hz` narrow viewport): zero colliding characters. |

---

### Workstream 2 — Multi-Path Haptic Diagnostic Lab & `VibrationAttributes` Probe (Day 1 PM · ~4 hours)

> **CRITICAL ENGINEERING DISCIPLINE:** Build the **5-Path Diagnostic Probe in Hardware Bench FIRST** and run it on **OnePlus CPH2569**, **realme RMX3990**, and **Nothing Phone (3a)** BEFORE finalizing automatic fallback selection! Empirical IMU measurements beat guessing every time.

| Ticket | Files | Exact Engineering Change | Verification |
| :--- | :--- | :--- | :--- |
| **HAL-04** | `core-sensors/.../DeviceCapabilityProfiler.kt` | Expand `DeviceCapabilities` to probe & expose:<br>• `vibratorIds: IntArray` (`VibratorManager.vibratorIds` on API 31+ — detects dual actuators on iQOO 16!)<br>• `hasFrequencyControl: Boolean` (`vibrator.hasFrequencyControl()` on API 31+)<br>• `qFactor: Float` (`vibrator.qFactor` on API 34+)<br>• `isHapticPlaybackSupported: Boolean` (`AudioManager.isHapticPlaybackSupported()` on API 29+)<br>• `isHapticGeneratorAvailable: Boolean` (`HapticGenerator.isAvailable()` on API 31+, logged for diagnostics only)<br>• `supportedPrimitives: List<String>` (`arePrimitivesSupported(CLICK, TICK, LOW_TICK, THUD, SPIN, QUICK_RISE)` on API 30+) | Unit test in `CoreSensorsUnitTest.kt`; display all fields in Hardware Bench Card 1. |
| **HAL-05** | `core-sensors/.../HapticActuator.kt` | 1. Add **API 33+ `VibrationAttributes` selector** on `RealHapticActuator` (`DEFAULT`, `USAGE_ACCESSIBILITY`, `USAGE_HARDWARE_FEEDBACK`, `USAGE_ALARM`) so we can empirically test if OnePlus CPH2569's `createOneShot` compression disappears under `USAGE_ACCESSIBILITY` or `USAGE_HARDWARE_FEEDBACK`!<br>2. Add **Path 1B (`BasicEnvelopeBuilder`)** fallback inside `probe()`/`pulse()` when `areEnvelopeEffectsSupported() == true` on API 36+ even if `frequencyProfile` fails the `110 Hz >= 0.8g` check. | Verify on OnePlus CPH2569 via Hardware Bench 8-point IMU sweep: compare `DR (dB)` and `R²` for `DEFAULT` vs `USAGE_ACCESSIBILITY` vs `USAGE_HARDWARE_FEEDBACK`. |
| **HAL-06** | `core-sensors/.../AudioHapticOggActuator.kt` *(NEW)*<br>`app/src/main/assets/haptics/` *(8 tiny `.ogg` files, ~15 KB total)* | Build **Path 3 (`MediaPlayer` + `ANDROID_HAPTIC=1` OGG)** prototype:<br>1. Write a tiny Python generator script `scripts/generate_haptic_oggs.py` using `scipy`/`soundfile` or `ffmpeg` + `vorbiscomment` to generate 8 mono-haptic 3-channel `.ogg` clips (`500 ms`, `48 kHz`): Ch1 = `0.0` (silence), Ch2 = `0.0` (silence), Ch3 = **110 Hz sine wave** at amplitudes `[0.08, 0.16, 0.28, 0.42, 0.58, 0.74, 0.88, 1.00]`, with Vorbis comment `ANDROID_HAPTIC=1`.<br>2. Play via `MediaPlayer` with `AudioAttributes.Builder().setUsage(USAGE_MEDIA).setHapticChannelsMuted(false).build()` and `setVolume(1f, 1f)`.<br>3. Gate strictly on `AudioManager.isHapticPlaybackSupported()`. | Run 8-step IMU sweep on OnePlus, Realme, and Nothing in Hardware Bench. Record `rawG[0..7]`, `DR (dB)`, `f* (Hz)`, and confirm **zero speaker hum**. |
| **HAL-07** | `core-sensors/.../MultiPathHapticProbe.kt` *(NEW)*<br>`app/.../bench/HardwareBenchScreen.kt` | Add **"Run 5-Path Haptic HAL & IMU Probe (~12s)"** card to Hardware Bench Card 2. It runs an automated sequential sweep using `RealImuSource` across:<br>1. `PATH_1_FOAM_ENVELOPE` (API 36+)<br>2. `PATH_2_AOSP_AMP` (Default vs `USAGE_ACCESSIBILITY` vs `USAGE_HARDWARE_FEEDBACK`)<br>3. `PATH_3_AUDIO_HAPTIC_110HZ` (if `isHapticPlaybackSupported`)<br>4. `PATH_4_COMPOSITION_PRIMITIVES` (scaled `0.1f..1.0f` if primitives supported)<br>5. `PATH_5_PWM_DIAGNOSTIC` (`createWaveform` duty cycles `10% → 100%`, diagnostic only)<br>6. `RAW_DEFAULT_AMPLITUDE_BUZZ` (`createOneShot(200, DEFAULT_AMPLITUDE)` sanity check)<br>Prints a clean table (`Path | Supported | g_min..g_max | DR (dB) | R² | Peak Hz | Verdict`) + **"Copy / Export Probe JSON"** button so teammates can WhatsApp the exact JSON to `ashum9`. | Build APK with `./scripts/package_installable.sh`, share via WhatsApp, run on all 3 phones. |

---

### Workstream 3 — Wire Proven Paths + ContactGuard Calibration (Day 2 · After Real-Device Data Comes Back)

> **Do NOT start Workstream 3 until we review the JSON/screenshots from Workstream 2!**

1. **Promote winning paths in `RealHapticActuator.kt`:**
   * If **Path 2 + `USAGE_ACCESSIBILITY`** improves OnePlus CPH2569's dynamic range (`DR`) and `R²` → make it the default for `LEGACY_AMP_CONTROL`.
   * If **Path 3 (`ANDROID_HAPTIC=1` 110 Hz OGG)** works on Qualcomm Snapdragon devices (OnePlus / Realme / Nothing / iQOO) with `DR >= 11 dB`, `R² >= 0.85`, `f* ≈ 110 Hz`, and zero acoustic leak → promote it right behind Path 1A FOAM (and generate a smooth 20–40 level lookup or real-time scaled OGG/PCM table so QUEST+ gets true 110 Hz sine-wave control!).
   * If **Path 4 (`Composition`)** shows real scaling on any `amp=false` device (`DR >= 11 dB`) → promote it; if IMU proves OEM clamps scale to `1.0f`, permanently keep it disabled.
   * **Never** promote Path 5 (`PWM`) to clinical SVPT; keep it Bench-only unless formally validated.
2. **OnePlus `ContactGuard` Light-Touch Tuning (`core-dsp/.../ContactGuard.kt`):**
   * Collect 3 short CSV traces via `TraceCollectorScreen` on OnePlus CPH2569: (a) calibration held lightly on two fingers, (b) light corner touch on fingertip/hallux, (c) free-air hold.
   * Check actual `g_meas / g_ref` ratios in `trace_*.csv`. Only adjust `freeAirRatio` (currently `0.94f`) or `CalibrationScreen` grip instructions based on measured trace numbers—and update `ContactGuardTest.kt` if thresholds change.

---

## 6. Finale-Day iQOO 16 Unboxing Protocol (First 5 Minutes)

The moment we get the physical **iQOO 16** in Bengaluru:
1. Install `Sparsh-Core-v2.0.0-release.apk` (no internet required).
2. Launch **`Sparsh HW Bench`** icon → turn **Replay Mode OFF**.
3. Screenshot **Card 1 (`Physical Silicon & Sensor Capabilities`)** — check:
   * `vibratorIds`: `[0]` or `[0, 1]` (does OriginOS expose X and Z as separate IDs or a unified dual-axis actuator?)
   * `amp=true?`, `env=true?`, `FOAM 110Hz >= 0.8g?`, `isHapticPlaybackSupported=true?`, `IMU Hz` (`>= 400 Hz?`)
4. Tap **`Run 5-Path Haptic HAL & IMU Probe`** with phone resting lightly on two fingers (do NOT grip tightly!).
5. Confirm winning clinical path shows **`DR >= 11 dB`**, **`R² >= 0.90`**, and **`f*`** cleanly away from Nyquist edge.
6. Run **30s Fingertip Stage Demo** + **Floor-Rest Hallux Check** + **Romberg Balance** + **Export A4 PDF** + **60s Self-Check (`7/7` green)**.

---

## 7. Checklist: What to Send Back to `ashum9` After Workstream 2

For **each physical phone** you test (`OnePlus CPH2569`, `realme RMX3990`, `Nothing Phone (3a)`, and any **Vivo / iQOO** phone you can borrow from friends!):

1. **Screenshot of Hardware Bench Card 1** (showing `vibratorIds`, `amp`, `env`, `isHapticPlaybackSupported`, `primitives`, `IMU Hz`).
2. **Screenshot + Exported JSON of the 5-Path Haptic HAL & IMU Probe** (showing `g_min`, `g_max`, `DR dB`, `R²`, `Peak Hz` for every path).
3. **One quick ear check for Path 3 (`Audio-Haptic 110 Hz OGG`):** Hold the phone near your ear—did you feel pure vibration with **zero speaker hum**, or did anything play out of the speaker?
4. **Confirmation on Realme & Nothing (`B1` & `B2` fix):** Can you complete **Intake → Romberg Balance → Results → A4 PDF** with **Replay Mode OFF**, and does the HUD text have zero overlap?
5. **Short `TraceCollector` CSVs from OnePlus CPH2569** (1 light-touch trace + 1 free-air trace) so we tune `ContactGuard` with real data instead of guessing.
