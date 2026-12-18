# Sparsh — Phase-Wise Implementation & Verification Plan (From Scratch)

> **Scope:** Complete, standalone engineering blueprint to build **Sparsh** (Pocket Biothesiometer + EO/EC Romberg Balance Screener + Deterministic Clinical Safety Firewall + Offline AI Co-Pilot + A4 PDF / FHIR R4 QR) from scratch in Pure Kotlin.
> **Zero Python ML Training · Zero `CAMERA` Permission · Zero `INTERNET` Permission.**

---

## 1. System Architecture & 5-Module Gradle Dependency Graph

### 1.1 Repository & Package Layout

```text
sparsh/
├── scripts/
│   ├── forbidden_claims_allowlist.txt
│   ├── grep_forbidden_claims.sh         # Static CI gate blocking diagnostic/prohibited strings
│   ├── verify_manifest_no_internet.sh   # Verifies APK permissions via aapt2
│   ├── push_model.sh                    # Optional sideload for gemma-3n-E2B-it-int4.litertlm
│   └── soak_10x.sh                      # 10-loop cold-start Replay soak test
├── test-fixtures/                       # Captured physical-phone CSV traces (for JVM & HIL replay)
└── android-app/
    ├── build.gradle.kts                 # Kotlin 2.5.0, AGP 9.x, JDK 21, minSdk=29, targetSdk=36
    ├── gradle/libs.versions.toml
    ├── core-dsp/                        # PURE KOTLIN JVM MODULE (0 Android imports, 0 per-sample allocs)
    │   └── src/main/kotlin/com/sparsh/dsp/
    │       ├── ImuRing.kt               # Pre-allocated lock-free FloatArray/LongArray circular buffer
    │       ├── Radix2Fft.kt             # Hann-windowed radix-2 FFT + Parseval band energy
    │       ├── Biquad.kt                # 2nd-order RBJ biquad + zero-phase forward-backward filtfilt
    │       ├── Calibrator.kt            # 8-step LRA-IMU sweep, PAVA, deadzone, OLS R2, alias-edge
    │       ├── ContactGuard.kt          # Physics ratio r, 3-12 Hz tremor, tiltDelta, 4-state classifier
    │       ├── QuestPlusEngine.kt       # 300-cell Weibull Bayesian posterior + min-entropy selection
    │       ├── ShamScheduler.kt         # SplitMix64 seeded sham catch-trial scheduler
    │       ├── SensoryExamSession.kt    # Trial state machine, timeout, gamma replay, V-eqv + 95% CI
    │       ├── RombergEngine.kt         # 50 Hz Madgwick (beta=0.041), ellipse, 3-band PSD, EO/EC Ratio
    │       ├── IdrsCalculator.kt        # MDRF IDRS (0-100) + inch-to-cm conversion
    │       ├── DnsSymptomChecker.kt     # 4-question DNS active-symptom override predicates
    │       ├── ClinicalFusion.kt        # Pure-function IWGDF tier + alphabetical flags
    │       ├── CanonicalJson.kt         # Deterministic numeric payload + SHA-256 checksum
    │       ├── FhirBundleBuilder.kt     # Minified FHIR R4 JSON Bundle builder
    │       └── model/Models.kt          # Immutable domain data classes & typed Outcome<T>
    ├── core-sensors/                    # ANDROID HARDWARE HAL
    │   └── src/main/kotlin/com/sparsh/sensors/
    │       ├── DeviceCapabilityProfiler.kt  # VibratorManager, FOAM, IMU minDelay, RAM check
    │       ├── HapticActuator.kt        # Path A (API 36+ PWLE 110 Hz) + Path B (Waveform 1-255)
    │       ├── ImuSource.kt             # HIGH_SAMPLING_RATE_SENSORS zero-GC ring writer
    │       ├── AcousticMaskingController.kt # Earphone-only pink noise (speaker hard-blocked)
    │       ├── ExamRunners.kt           # CalibrationRunner, SensoryExamRunner, RombergRunner
    │       └── AssetFixtureReplay.kt    # Deterministic CSV Replay HAL for offline demos & soak
    ├── core-vault-pdf/                  # LOCAL VAULT, A4 PDF & OFFLINE QR
    │   └── src/main/kotlin/com/sparsh/vault/
    │       ├── SparshDatabase.kt        # Room v1 database + immutable ReportDao (zero @Update)
    │       ├── VaultMappers.kt          # Domain <-> Entity mappers
    │       ├── SampleHistorySeeder.kt   # 5-visit watermarked 6-month demo history toggle
    │       ├── QrEncoder.kt             # zlib level 9 + RFC 9285 Base45 (SPARSH1:) ZXing QR
    │       └── PdfReportGenerator.kt    # 1-page A4 vector PdfDocument + Noto Sans Devanagari
    ├── core-ai-edge/                    # LIFECYCLE-MANAGED OFFLINE CO-PILOT
    │   └── src/main/kotlin/com/sparsh/ai/
    │       ├── Gemma3nCoPilot.kt        # LiteRT-LM singleton + PowerManager thermal headroom guard
    │       ├── ClinicalPromptBuilder.kt # Grounded EN/HI prompt + Clinical Copy Guide rules
    │       ├── CarePlanValidator.kt     # Rules V1-V6 (no drugs, no ungrounded numbers, no diagnosis)
    │       ├── DeterministicCarePlan.kt # Bilingual EN/HI template fallback (works with 0 VLM)
    │       ├── VoiceExamListener.kt     # Optional offline "Haan/Nahi" & "Yes/No" cue hook
    │       └── OfflineTts.kt            # Android TextToSpeech offline wrapper
    └── app/                             # COMPOSE UI, 2-PHASE LIFECYCLE & TELEMETRY
        └── src/main/kotlin/com/sparsh/app/
            ├── lifecycle/ExamLifecycleManager.kt  # Strict Phase A <-> Phase B memory barrier
            ├── hud/TelemetryHudSheet.kt           # Live fs, f*, a_rms, TrafficStats, RAM, thermal
            ├── hud/HardwareSelfCheckRunner.kt     # 60-second 7-row Hardware Self-Check JSON
            ├── dev/TraceCollectorScreen.kt        # SCR-09 hidden raw IMU CSV recorder
            └── ui/screens/                        # SCR-01..SCR-07 Compose screens (EN/HI)
```

### 1.2 Strict Architectural Rules
1. **Module DAG:** `:core-dsp` has **zero** dependencies on Android, AndroidX, or Coroutines (enforced by Gradle task `verifyCoreDspPurity`). `:core-sensors`, `:core-vault-pdf`, and `:core-ai-edge` depend only on `:core-dsp`. `:app` wires all four.
2. **Zero-Allocation Sensor Path:** `ImuSource.onSensorChanged()`, `Calibrator`, `ContactGuard`, `QuestPlusEngine`, and `RombergEngine` must allocate **0 bytes** per sample (`ThreadMXBean.getThreadAllocatedBytes == 0` verified in tests).
3. **Strict 2-Phase Memory Rule:** `ExamLifecycleManager` guarantees Phase A (400 Hz IMU + LRA haptics) is completely unregistered and closed before Phase B (`Gemma 3n E2B`) can load, and blocks Phase A re-entry until `releaseLlm()` finishes.
4. **Zero Network & Camera:** `AndroidManifest.xml` declares only `VIBRATE`, `HIGH_SAMPLING_RATE_SENSORS`, and optional `RECORD_AUDIO`; `INTERNET` and `ACCESS_NETWORK_STATE` are stripped with `tools:node="remove"`, and `CAMERA` is omitted.

---

## 2. 3-Person Team Ownership Split & Git Workflow

To eliminate merge conflicts, each teammate owns distinct modules and merges into `main` via Pull Requests:

| Member | Branch | Owned Directories | Integration Contract |
| :--- | :--- | :--- | :--- |
| **Member A (DSP, Psychophysics & Fusion)** | `feat/core-dsp` | `android-app/core-dsp/**` | Exports pure-Kotlin engines (`Calibrator`, `ContactGuard`, `SensoryExamSession`, `RombergEngine`, `ClinicalFusion`, `FhirBundleBuilder`) & `Outcome<T>` |
| **Member B (Hardware, Sensors & Bench)** | `feat/sensors-replay` | `android-app/core-sensors/**`, `test-fixtures/**`, `app/dev/TraceCollectorScreen.kt`, `app/hud/HardwareSelfCheckRunner.kt` | Delivers physical CSVs, tuned `ContactGuardConfig`, working `HapticActuator` / `ImuSource` / `AssetFixtureReplay`, and 6-row Physical Bench Validation |
| **Member C (UI, Vault, PDF & AI Co-Pilot)** | `feat/ui-vault-ai` | `android-app/core-vault-pdf/**`, `android-app/core-ai-edge/**`, `android-app/app/src/**/ui/**`, `ExamLifecycleManager.kt`, `scripts/**` | Delivers Room vault, A4 PDF + QR, `Gemma3nCoPilot` + `CarePlanValidator`, Compose screens `SCR-01..08`, and CI safety/soak scripts |

---

## 3. Phase-Wise Implementation Guide (Phase 0 → Phase 5)

### Phase 0 — Repo Bootstrap, Build Gates & Hardware Probe
**Goal:** Compilable 5-module Android skeleton with automated purity/privacy gates and physical-phone trace capture on Day 1.

1. **Gradle & Manifest Setup (Member C):**
   - Initialize `settings.gradle.kts`, `libs.versions.toml`, and the 5 modules (`minSdk = 29`, `targetSdk = 36`, `compileSdk = 36`, `arm64-v8a` only).
   - Add Gradle task `verifyCoreDspPurity` that scans `core-dsp/src/main` and fails on any `android.`, `androidx.`, or `kotlinx.coroutines.` import.
   - Write `scripts/grep_forbidden_claims.sh` (with `forbidden_claims_allowlist.txt` for negated disclaimers) and `scripts/verify_manifest_no_internet.sh` (`aapt2 dump permissions`).
2. **Hardware Probe & Trace Collector (Member B):**
   - Implement `DeviceCapabilityProfiler.kt` to inspect `VibratorManager`, `hasAmplitudeControl()`, API 36+ `areEnvelopeEffectsSupported()` + `getFrequencyProfile()`, `SensorManager` minDelay, and `ActivityManager.MemoryInfo`.
   - Implement `TraceCollectorScreen.kt` (`SCR-09`) to record 7 labeled CSV presets (`timestamp_ns,ax,ay,az,gx,gy,gz,cmd_amp,cmd_freq_hz,label`): `lra_sweep.csv`, `optimal_touch.csv`, `over_damped.csv`, `free_air.csv`, `tremor_motion.csv`, `romberg_eo.csv`, `romberg_ec.csv`.
* **Phase 0 Exit Gate:** `./gradlew :app:assembleDebug`, `verifyCoreDspPurity`, `grep_forbidden_claims.sh`, and `verify_manifest_no_internet.sh` all pass; 7 raw CSV traces pulled from a physical Android phone into `test-fixtures/`.

---

### Phase 1 — Pure-Kotlin DSP, Psychophysics & Clinical Fusion (`:core-dsp`)
**Goal:** Complete deterministic math engine verified on laptop JVM in `< 2 s` before touching Android UI.

1. **Ring Buffer, FFT & Biquads (Member A):**
   - `ImuRing.kt`: Pre-allocated circular buffers (`capacity = 8192`) with timestamp-range slice iterators.
   - `Radix2Fft.kt`: Periodic Hann window, in-place radix-2 FFT ($N = 256$ for LRA, $N = 1024$ for Romberg PSD), Parseval band energy helper (`±3` native bins).
   - `Biquad.kt`: RBJ 2nd-order HP/LP biquads + reflected-edge forward-backward `filtfilt`.
2. **Calibration & Contact Guard (Member A + Member B):**
   - `Calibrator.kt`: Median $\Delta t$ rate estimator, `gyroRms > 1.5 rad/s` motion gate, $\Delta P(k) = \max(P_{255}(k)-P_0(k), 0)$ lock, PAVA monotonicity + `1e-6 * i` ramp, `deadzoneAmpMin` (`SNR >= 6 dB`), OLS `fitR2`, Nyquist alias-edge detection.
   - `ContactGuard.kt`: 3×100 ms sub-window `g_meas`, ratio $r = g_{\text{meas}}/g_{\text{ref}}$, 3–12 Hz tremor cascade, `tiltDeltaDeg`, 4-state classifier. **Member B** runs a tuning script on Day-1 `free_air.csv` and `optimal_touch.csv` to lock `freeAirRatio` and `freeAirMicroMaxG`.
3. **Bayesian QUEST+ & Sham Engine (Member A):**
   - `QuestPlusEngine.kt`: 60 $\alpha$ × 5 $\beta$ Weibull grid, `update(measuredDeliveredG, feltYes)` using IMU-measured `log10(g_meas)`, `nextCmdAmp()` minimizing $\mathbb{E}[H \mid x]$ over 40 candidates.
   - `ShamScheduler.kt` & `SensoryExamSession.kt`: `SplitMix64` sham scheduling, bit-identical passed shams, dynamic $\gamma$ replay on failed shams, `aboveDeviceRange` (`OVER_CEILING`), provisional `V-eqv` + 95% credible interval.
4. **EO + EC Romberg Balance Engine (Member A):**
   - `RombergEngine.kt`: 50 Hz linear resampling (1.0 s settling discard), Madgwick quaternion filter ($\beta = 0.041$), 5 Hz zero-phase Butterworth, 95% ellipse $A_{95}$, path velocity, 3-band PSD, Stability Score (0–100), and **EO/EC Romberg Ratio** ($R_{\text{Romberg}}$), plus 25° tilt & $>2.5\text{ m/s}^2$ stumble abort.
5. **Intake, Fusion & Canonical FHIR Payload (Member A):**
   - `IdrsCalculator.kt` + `DnsSymptomChecker.kt`: MDRF IDRS + 4 foot-history flags + 4 DNS symptom override toggles.
   - `ClinicalFusion.kt`: Pure-function tier + alphabetical flags (`SYMPTOM_OVERRIDE_REVIEW`, `OVER_CEILING_ELEVATED_RISK`, `BALANCE_WITHOUT_SENSORY_LOSS`, `HIGH_IDRS_UNDIAGNOSED`, `LOW_CATCH_HONESTY`, `PROGRESSIVE_DRIFT`).
   - `CanonicalJson.kt` + `FhirBundleBuilder.kt`: Deterministic SHA-256 payload + minified FHIR R4 JSON.
* **Phase 1 Exit Gate:** `./gradlew :core-dsp:check :core-dsp:slowTest` passes 100% (all `UT-*`, `MC-QP-*`, `RP-HIL-*`).

---

### Phase 2 — Hardware Drivers, Acoustic Masking & Replay HAL (`:core-sensors`)
**Goal:** Wire real phone haptics, 400+ Hz IMU, earphone-only masking, and CSV Replay behind clean interfaces.

1. **Haptics & IMU (Member B):**
   - `HapticActuator.kt`: Path A (`WaveformEnvelopeBuilder` 110 Hz on API 36+ when FOAM $\ge 0.8g$) and Path B (`VibrationEffect.createWaveform` 1–255 fallback); measures `actuatorLatencyMs` on first 10 ms block exceeding 50% steady band energy.
   - `ImuSource.kt`: Registers `TYPE_ACCELEROMETER_UNCALIBRATED` + `TYPE_GYROSCOPE` with `SENSOR_DELAY_FASTEST` (`HIGH_SAMPLING_RATE_SENSORS`), writing zero-GC into `ImuRing`. *(Gotcha: never use `TYPE_LINEAR_ACCELERATION`—its software low-pass destroys 130–230 Hz vibration.)*
2. **Acoustic Masking & Runners (Member B):**
   - `AcousticMaskingController.kt`: Checks `AudioManager.getDevices(GET_DEVICES_OUTPUTS)` for wired/BT earphones; plays soft pink noise **only** through earphones (strictly blocked on phone speaker) and logs `EARPHONES_ACTIVE` vs. `UNMASKED_QUIET_ROOM`.
   - `ExamRunners.kt`: `CalibrationRunner` (including Nyquist alias-edge one-time retry), `SensoryExamRunner` (Floor-Rest & 30s Demo, Volume keys + UI), `RombergRunner` (15 s EO + 15 s EC, plus 15 s EC Quick-Demo).
   - `AssetFixtureReplay.kt`: Parses real `assets/fixtures/*.csv` to drive deterministic offline demos and soak tests.
* **Phase 2 Exit Gate:** Physical phone checkpoints pass—light touch accepted, flat palm press triggers `OVER_DAMPED` auto-pause, EO+EC Romberg yields $R_{\text{Romberg}} > 1.0$, and 400 Hz IMU unregisters cleanly on screen exit.

---

### Phase 3 — Local Vault, 6-Month Trend, A4 Doctor PDF & FHIR QR (`:core-vault-pdf`)
**Goal:** Tamper-evident offline storage, longitudinal trend charts, and clinical handover exports.

1. **Room SQLite Vault (Member C):**
   - `SparshDatabase.kt` & `VaultMappers.kt`: Stores `PatientProfile`, `CalibrationProfile` (24 h TTL), and `ScreeningReportEntity`. `ReportDao` must have **zero `@Update` methods** on numeric/tier columns.
   - `SampleHistorySeeder.kt`: 5-visit watermarked 6-month demo history toggle.
2. **QR & A4 PDF Export (Member C):**
   - `QrEncoder.kt`: `zlib` level 9 + RFC 9285 Base45 `SPARSH1:` ZXing QR (`<=` version 33, ECC M/L).
   - `PdfReportGenerator.kt`: 1-page A4 vector `PdfDocument` bundling Noto Sans Devanagari, 3-ring summary, raw `g RMS` / `μm` / `dB` / $f^*$, Romberg Ratio, acoustic masking state, DNS symptom flags, 6-month trend sparkline, and SHA-256 QR.
* **Phase 3 Exit Gate:** `QrEncoderAndFirewallTest` and instrumented `VaultAndPdfInstrumentedTest` pass (single-page A4 `PdfRenderer`, Devanagari ink check, ZXing QR round-trip).

---

### Phase 4 — Offline Co-Pilot, 2-Phase Memory Barrier & Compose UI (`:core-ai-edge` + `:app`)
**Goal:** Accessible bilingual UI (`SCR-01`–`SCR-09`) with strict 2-phase memory isolation and safe AI guidance.

1. **2-Phase Memory Barrier (Member C):**
   - `ExamLifecycleManager.kt`: Enforces strict teardown of Phase A (IMU + LRA) before Phase B (`Gemma 3n E2B`) initializes, and blocks Phase A re-entry until `releaseLlm()` completes.
2. **Offline Co-Pilot & Fallbacks (Member C):**
   - `DeterministicCarePlan.kt`: Medically reviewed EN & HI templates (works with 0 VLM weights or RAM $< 6\text{ GB}$).
   - `Gemma3nCoPilot.kt` + `CarePlanValidator.kt` (`V1`–`V6`): Sideloaded `gemma-3n-E2B-it-int4.litertlm`, `PowerManager.getThermalHeadroom(10)` guard (`>= 0.85` → reduce tokens `1024 -> 512` or CPU/template fallback), `OfflineTts.kt`.
3. **Jetpack Compose Screens (`SCR-01`–`SCR-09`) (Member C):**
   - Material 3 UI with $\ge 56\text{ dp}$ touch targets, EN/HI string switching (`values/strings.xml`, `values-hi/strings.xml`), Volume Up/Down exam answers, optional `VoiceExamListener.kt` (`"Haan/Nahi"`), `TelemetryHudSheet.kt`, and `HardwareSelfCheckRunner.kt`.
* **Phase 4 Exit Gate:** All instrumented Compose/a11y/lifecycle/zero-network tests pass; RAM drops back `< 250 MB` after `releaseLlm()`.

---

### Phase 5 — Physical Bench Validation, Soak Testing & Release Readiness
**Goal:** Prove physical accuracy, thermal/memory endurance, and stage readiness on real silicon (dev phone + iQOO 16).

---

## 4. Comprehensive Testing & Verification Strategy

Development follows a **two-speed testing loop**: iterate in **`< 2 s` on the laptop JVM** for all signal processing and psychophysics, and verify on a physical phone over **Wireless ADB + `scrcpy`** at 5 focused hardware checkpoints.

### 4.1 Suite 1 — Fast JVM Unit Tests (`./gradlew :core-dsp:test`)

| Test Group | IDs | What Is Asserted |
| :--- | :--- | :--- |
| **Calibration & FFT** | `UT-CAL-01..08` | Synthetic 160 Hz + $1g$ + jitter locks $f^* \in 160 \pm 2\text{ Hz}$; median $\Delta t$ ignores single outlier; `gyroRms > 1.5` returns `Retry("CAL_MOTION")`; PAVA resolves non-monotonic pair + `1e-6` ramp; `deadzoneAmpMin` picks `SNR >= 6 dB`; Nyquist alias-edge triggers `ALIAS_EDGE`. |
| **Contact Guard** | `UT-CG-01..08` | 4-state priority order; 6 Hz hand tremor (`0.099 g`) triggers `MOTION_ARTIFACT` while 170 Hz motor vibration (`0.30 g`) is rejected by 3–12 Hz cascade (`gain = 0.0005`); $\Delta\theta = 8.57^\circ$ triggers abort; sham trials bypass damping check. |
| **QUEST+ & Sham** | `UT-QP-01..10` | `update()` evaluates likelihood at *measured* `log10(g_meas)` not `cmdAmp`; entropy selector picks maximum information gain; passed sham leaves posterior bit-identical; failed sham updates $\gamma$ and replays trials; `cmdAmp = 255` missed $3\times$ sets `aboveDeviceRange = true`; `V-eqv` & 95% CI match analytic reference. |
| **Romberg EO+EC** | `UT-RB-01..08` | Static 35° phone pitch yields $A_{95} = 0.000\text{ deg}^2$; synthetic 1 Hz ($\pm 2^\circ$ AP, $\pm 1^\circ$ ML) ellipse yields $A_{95} = 18.82 \pm 0.5\text{ deg}^2$ & `psdProprioceptivePct > 99%`; 3 PSD bands sum to $100 \pm 0.1\%$; EO+EC computes exact $R_{\text{Romberg}}$; $>25^\circ$ tilt or $>2.5\text{ m/s}^2$ aborts. |
| **IDRS & DNS** | `UT-IDRS-01..08` | Exhaustive check of all 108 IDRS answer combinations; inch-to-cm (`31.4 in -> 0 pts`, `31.5 in -> 10 pts` female); out-of-range age/waist blocked; any DNS symptom toggle sets `SYMPTOM_OVERRIDE_REVIEW`. |
| **Clinical Fusion & QR** | `UT-FUS-01..10`, `UT-QR-01..04` | Exhaustive 32-row IWGDF truth table; alphabetical flag ordering; 6-month `PROGRESSIVE_DRIFT` (`>= +3.0 V-eqv`); canonical JSON SHA-256 stability; Base45 + zlib + FHIR R4 round-trip fits QR version $\le 33$. |

### 4.2 Suite 2 — Slow Monte Carlo & Zero-Allocation Tests (`./gradlew :core-dsp:slowTest`)
* **`MC-QP-01..05` (1,000-Patient Virtual Cohort):** Simulates 1,000 virtual patients with $\pm 20\%$ random pressure variation (`seed = 20261217`):
  * Honest patients inside deliverable range: median absolute error $\le 0.06\ \log_{10}(g)$, mean $\le 13$ real trials.
  * Chronic guessers (70% false-alarm rate): $\ge 95\%$ graded `UNRELIABLE_RETEST_ADVISED`.
  * Insensate patients: $\ge 25\text{ V-eqv}$ (or `aboveDeviceRange`) in $100\%$ of runs when $g_{\text{free}}(255) \ge 0.45g$.
  * Outputs sensitivity/specificity report around `25 V-eqv` to `build/reports/mc_report.json`.
* **`RP-HIL-08` (Zero-GC & Latency Probe):** Uses `java.lang.management.ThreadMXBean.getThreadAllocatedBytes()` to assert **0 bytes allocated** inside `ContactGuard`, `QuestPlusEngine`, and `RombergEngine` step loops, and `< 0.5 ms` per trial update.

### 4.3 Suite 3 — Record-Once, Replay-Forever HIL CSV Tests (`RP-HIL-01..07`)
1. Record the 7 physical CSVs via `TraceCollectorScreen` (`SCR-09`) and `adb pull` into `test-fixtures/` and `app/src/main/assets/fixtures/`.
2. Tune `ContactGuardConfig.freeAirRatio` & `freeAirMicroMaxG` from `free_air.csv` and `optimal_touch.csv`.
3. Run `FixtureReplayTest.kt`:
   * `RP-HIL-01`: Monotonically increasing timestamps & valid CSV headers.
   * `RP-HIL-02`: `lra_sweep.csv` calibrates to `Outcome.Ok`, strictly increasing LUT, bit-identical across runs.
   * `RP-HIL-03`: `optimal_touch.csv`, `over_damped.csv`, `tremor_motion.csv`, `free_air.csv` achieve $\ge 90\%$ classification accuracy against CSV labels.
   * `RP-HIL-04`: `romberg_eo.csv` & `romberg_ec.csv` return `Outcome.Ok` with $R_{\text{Romberg}} > 1.0$ and PSD sum $= 100 \pm 0.1\%$.
   * `RP-HIL-07`: End-to-end replay through `ClinicalFusion` twice produces bit-identical numeric fields and SHA-256 checksum.

### 4.4 Suite 4 — AI Safety & Privacy Gates (`SAF-01..08`, `IT-NET-01..04`)
* `SAF-01`: `./scripts/grep_forbidden_claims.sh .` returns `0` matches across `.kt`, `.xml`, `.md`.
* `SAF-04..07`: `CarePlanValidatorTest` verifies `V1` (rejects drug/dose strings), `V2` (rejects ungrounded numbers incl. Devanagari digits), `V3` (rejects diagnosis claims), `V4` (rejects tier contradictions & enforces doctor referral), `V5` (forbidden claims), `V6` (script ratio & truncation fallback).
* `SAF-08`: Reflection test asserting `ReportDao` has **zero `@Update` methods**.
* `IT-NET-01..04`: `./scripts/verify_manifest_no_internet.sh app-release.apk` confirms no `INTERNET` permission; `OfflineNetworkInstrumentedTest` confirms `TrafficStats` TX/RX $= 0\text{ B}$ during a full exam in Airplane Mode.

### 4.5 Suite 5 — Instrumented, Endurance Soak & ADB Profiling
* **`IT-LIFE-01..03`:** Verifies Phase A → Phase B strict close order (`ImuSource -> HapticActuator -> Gemma3nCoPilot`), Phase A re-entry blocked while VLM alive, and idempotent `releaseLlm()`.
* **`IT-PDF-01..05`:** Renders A4 PDF via `PdfRenderer` (single page), verifies Hindi Devanagari ink, decodes ZXing QR Base45+zlib+FHIR R4, and verifies SHA-256 match.
* **`SOAK-01` (`./scripts/soak_10x.sh`):** Executes 10 consecutive cold-start → Replay exam → Room → A4 PDF loops; asserts `10/10 OK`, zero crashes/ANRs, and stable PSS (`< 250 MB`).
* **ADB Profiling Commands (Run After Checkpoints):**
  ```bash
  adb shell dumpsys meminfo com.sparsh.app | grep "TOTAL PSS"
  adb shell dumpsys thermalservice | grep -E "Status|Temperature"
  adb shell dumpsys gfxinfo com.sparsh.app framestats | head -n 25
  adb shell dumpsys batterystats com.sparsh.app | head -n 40
  ```

### 4.6 Suite 6 — 6-Row Zero-Budget Physical Bench Validation (5–10 Volunteers + Phyphox)

| # | Validation Test | Protocol | Target Benchmark |
| :-: | :--- | :--- | :--- |
| **1** | **6-Face `1.00g` IMU Traceability** | Rest phone flat on $\pm X, \pm Y, \pm Z$ faces vs. $g = 9.80665\text{ m/s}^2$ | Scale error **$< 1\text{–}2\%$** |
| **2** | **OEM Factory FOAM Check (API 36+)** | Compare IMU peak $g$ at `drive = 255` vs. `getMaxOutputAccelerationGs()` | Agreement within **$\pm 1.5\text{ dB}$** |
| **3** | **Dual-Phone Phyphox Linearity** | Mechanically couple 2 phones across 5 drive levels (10–100%) | Linearity **$R^2 \ge 0.98$**, MAE **$< 1.5\text{ dB}$** |
| **4** | **Test-Retest Repeatability & Sham** | 3 fingertip/hallux trials $\times$ 5–10 volunteers | **CV $< 15\%$**, **ICC $\ge 0.80$**, **Sham FPR $< 15\%$** |
| **5** | **Anatomical Gradient (Zero Props)** | Same volunteer: Index Fingertip vs. Hallux vs. Heel | Monotonic rise: **Fingertip ($<10\text{ V}$) < Hallux ($<15\text{ V}$) < Heel** |
| **6** | **Ice-Water Sensory Attenuation** | Baseline fingertip (~32°C) vs. 60–90 s ice pack (~20°C) vs. 5 min recovery | **+5 to +12 dB shift** (~1.8×–4× higher $a_{\text{rms}}$), returning to baseline |

### 4.7 Five Physical-Phone Checkpoints
1. **Checkpoint 1 (Phase 0):** `hasAmplitudeControl == true`, IMU $f_s \ge 400\text{ Hz}$, 6-face `1.00g` error $< 2\%$, 7 raw CSVs pulled.
2. **Checkpoint 2 (Phase 2):** Light corner touch accepted ($0.45 \le r \le 0.94$), flat palm press triggers `OVER_DAMPED` auto-pause, 30 s fingertip demo finishes cleanly, 0% sham trials visually indistinguishable.
3. **Checkpoint 3 (Phase 2):** 15 s EO + 15 s EC Romberg yields $R_{\text{Romberg}} > 1.0$, intentional stumble triggers $>2.5\text{ m/s}^2$ abort, 400 Hz IMU unregisters on exit.
4. **Checkpoint 4 (Phase 3–4):** With **Airplane Mode ON**, complete intake (IDRS + DNS) → exam → A4 PDF + QR + offline AI/template TTS; confirm RAM drops back `< 250 MB`.
5. **Checkpoint 5 (Phase 5):** `soak_10x.sh` 10/10 pass, `app-release.apk < 25 MB`, `verify_manifest_no_internet.sh` PASS, `grep_forbidden_claims.sh` PASS, and 6-row Physical Bench Table populated.
