# Sparsh — Member A Implementation Plan (`feat/core-dsp`)
> **Role:** DSP, Psychophysics & Clinical Safety Fusion Lead
> **Git Branch:** `feat/core-dsp` (branched from `main`)
> **Reference Context:** Read this plan alongside `SPARSH_CORE_PRD.md`, `SPARSH_CORE_IMPLEMENTATION_PLAN.md`, and `SPARSH_TECHNICAL_BLUEPRINT.md`.

---

## 1. Scope, Owned Files & Hard Engineering Rules

### 1.1 Strictly Owned Directories
You **ONLY** create and edit files inside:
* `android-app/core-dsp/src/main/kotlin/com/sparsh/dsp/**`
* `android-app/core-dsp/src/test/kotlin/com/sparsh/dsp/**`

### 1.2 Forbidden Directories (DO NOT TOUCH)
To guarantee zero merge conflicts with your teammates:
* **NEVER** create or edit files in `core-sensors/`, `core-vault-pdf/`, `core-ai-edge/`, `app/`, `scripts/`, or `test-fixtures/`.
* **Exception (Post-`SYNC-2`):** You only read `test-fixtures/*.csv` in `FixtureReplayTest` after `feat/sensors-replay` merges them into `main`.

### 1.3 Non-Negotiable Architecture Rules
1. **Pure Kotlin JVM Only:** `:core-dsp` must have **zero** `android.*`, `androidx.*`, or `kotlinx.coroutines.*` imports. The Gradle task `verifyCoreDspPurity` will fail the build if any slip in.
2. **Zero Per-Sample Heap Allocations:** `ImuRing`, `ContactGuard`, `QuestPlusEngine`, and `RombergEngine` step/update paths must allocate **0 bytes** (`ThreadMXBean.getThreadAllocatedBytes == 0` verified in `RP-HIL-08`). Pre-allocate all scratch arrays (`FloatArray`, `DoubleArray`, `LongArray`) at construction.
3. **Zero Forbidden Clinical Claims:** Never write `"diagnoses diabetes"`, `"diagnoses neuropathy"`, `"clinically validated VPT"`, `"AI doctor"`, `"bloodless glucose"`, `"mg/dL"`, `"HbA1c %"`, `"SpO2"`, `"StO2"`, or `"°C"` in comments, strings, or test names. Always run `./scripts/grep_forbidden_claims.sh .` before committing.

---

## 2. Synchronization Gate Check Before Starting

> ### ⛔ HARD STOP — SYNC-0 REQUIRED (DO NOT PROCEED OR STUB)
> Before writing any code in Phase 1, verify that `android-app/core-dsp/build.gradle.kts` and `android-app/settings.gradle.kts` exist on `main`.
>
> **If they are missing:**
> 1. **STOP IMMEDIATELY.** Do **NOT** create your own Gradle root files, `settings.gradle.kts`, or `libs.versions.toml` (doing so will cause root-level merge conflicts with Member C).
> 2. **Notify the user:** *"SYNC-0 is not complete yet. Please ask Member C (`feat/ui-vault-ai`) to merge Phase 0 (Gradle 5-module skeleton + build gates) into `main`, then run `git fetch origin && git merge origin/main` on `feat/core-dsp` before resuming."*

Once `SYNC-0` is present on your branch, proceed through Phases 1–5 without any further dependency on Member B or Member C.

---

## 3. Phase-Wise Implementation (`feat/core-dsp`)

### Phase 1 — Domain Contracts, Ring Buffer, FFT & Biquad Primitives
**Goal:** Establish immutable domain models shared across the entire app and zero-allocation DSP building blocks.

1. **`model/Models.kt` & `ClinicalConstants.kt`:**
   * Define `Outcome<out T>` (`Ok(value)`, `Retry(code, message)`, `Unavailable(code, message)`).
   * Define `LraDriverMode` (`API_36_ENVELOPE`, `LEGACY_AMP_CONTROL`), `ExamSite` (`HALLUX_RIGHT`, `HALLUX_LEFT`, `FINGERTIP_DEMO`), `ContactState` (`OPTIMAL_LIGHT_TOUCH`, `OVER_DAMPED`, `FREE_AIR_NO_CONTACT`, `MOTION_ARTIFACT`), `ReliabilityGrade` (`RELIABLE`, `UNRELIABLE_RETEST_ADVISED`, `INCOMPLETE`), `IdrsBand` (`LOW`, `MODERATE`, `HIGH`), `RiskTier` (`TIER_0_VERY_LOW`, `TIER_1_LOW`, `TIER_2_MODERATE`, `TIER_3_HIGH`).
   * Define immutable data classes: `CalibrationProfile`, `GuardFeatures`, `SensoryTrial`, `SensoryExamResult`, `RombergPhaseMetrics`, `RombergResult` (including `rombergRatio`, `areaRatio`, `stabilityPct`, `eyesOpenMetrics`, `eyesClosedMetrics`), `PatientProfile`, `DnsSymptoms`, `FootHistory`, `ClinicalFusionInputs`, `ScreeningReport`.
   * Store `ClinicalConstants` (`K_VEQV_UM_PER_V2 = 0.0102f`, `DEFAULT_RESONANT_HZ = 180f`, `VEQV_AT_RISK = 15.0f`, `VEQV_HIGH_RISK = 25.0f`).
2. **`ImuRing.kt`:**
   * Pre-allocated circular buffers (`capacity = 8192`) for `tNs: LongArray`, `ax/ay/az: FloatArray`, `gx/gy/gz: FloatArray`.
   * Lock-free `push(...)` and timestamp-window extraction helpers (`copyWindow(...)` into caller-owned scratch arrays, 0 allocations).
3. **`Radix2Fft.kt` & `BandEnergy.kt`:**
   * Periodic Hann window + in-place radix-2 FFT ($N = 256$ for LRA calibration/guard, $N = 1024$ for Romberg PSD).
   * Parseval band energy helper `bandEnergyG2(powerSpectrum, windowS2, centerBin, halfWidthBins, minBin)` summing $\pm 3$ native bins around $k^*$.
4. **`Biquad.kt`:**
   * 2nd-order RBJ biquad (`Q = 0.7071`) for 3 Hz high-pass and 12 Hz low-pass (tremor cascade) and 5 Hz low-pass (Romberg smoothing).
   * Reflected-edge forward-backward `filtfilt` producing exact zero-phase response.

### Phase 2 — Closed-Loop Calibration (`FR-01`) & Physics-Ratio Contact Guard (`FR-02`)
**Goal:** Implement device-independent LRA–IMU calibration and real-time contact/damping rejection.

1. **`Calibrator.kt` (`FR-01`):**
   * `estimateSampleRateHz()` & `jitterIqrMs()` using in-place insertion sort on a pre-allocated `LongArray` scratch buffer ($f_s = 10^9 / \text{median}(\Delta t)$).
   * Gates: `fs < 100 Hz` → `Unavailable("CAL_LOW_IMU_RATE")`; `100 <= fs < 350` → warning `IMU_RATE_BELOW_OPTIMAL`; `gyroRms > 1.5 rad/s` → `Retry("CAL_MOTION")`.
   * Compute 8 slot spectra $P_i(k)$ over middle `100 ms` (`+20 ms` to `+120 ms`), lock $k^* = \arg\max \max(P_{255}(k) - P_0(k), 0)$ for $k \in [k_{\min}, N/2]$.
   * Compute $g_{\text{free}}(a_i) = \sqrt{\max(E_i - E_0, 0)}$; gate $g_{\text{free}}(255) < 0.05g$ → `Retry("CAL_WEAK_ACTUATOR")`.
   * `pavaStrict(values, eps = 1e-6f)` Pool Adjacent Violators + strictly increasing ramp; piecewise-linear `lutAmpToG()` and `lutGToAmp()`.
   * `deadzoneAmpMin` where $\text{SNR}_{\text{dB}} = 20\log_{10}(g_{\text{free}}(a)/\text{noiseFloorG}) \ge 6.0\text{ dB}$ for all higher amplitudes; OLS `fitR2` (`< 0.90` warning `LOW_LINEARITY`).
   * Nyquist alias-edge check ($f_s/2 - f^* < 15\text{ Hz}$ or $f^* < 28\text{ Hz}$) flagging `WARN_ALIAS_EDGE` for runner retry.
2. **`ContactGuard.kt` (`FR-02`):**
   * `ContactGuardConfig` with default `freeAirRatio = 0.94f`, `freeAirMicroMaxG = Float.POSITIVE_INFINITY` (Member B will tune these two constants on Day-1 physical traces after `SYNC-1`).
   * `extract()` analyzes 3×100 ms steady-state sub-windows (`+100, +200, +300 ms`) inside the 500 ms pulse to compute $g_{\text{meas}}$, $g_{\text{ref}}$, and $r = g_{\text{meas}}/\max(g_{\text{ref}}, 10^{-4})$, plus `gyroRms`, 3–12 Hz `tremorG`, `tiltDeltaDeg`, and pre-pulse `microG` into a reusable `GuardFeatures` object.
   * `classify()` enforces exact 5-priority rules: non-finite/motion (`gyroRms > 0.35`, `tremorG > 0.08`, `tiltDeltaDeg > 8°`) → `MOTION_ARTIFACT`; sham/sub-deadzone → `OPTIMAL_LIGHT_TOUCH`; $r < 0.45$ → `OVER_DAMPED`; `cmdAmp >= deadzone + 20 && r > freeAirRatio && microG < freeAirMicroMaxG` → `FREE_AIR_NO_CONTACT`; otherwise `OPTIMAL_LIGHT_TOUCH`.

### Phase 3 — Physics-Coupled Bayesian QUEST+ & 0% Sham Engine (`FR-03`)
**Goal:** Implement the 300-cell Bayesian threshold estimator and seeded sham catch-trial logic.

1. **`QuestPlusEngine.kt`:**
   * 60 evenly spaced $\alpha \in [\log_{10}(\max(1.5\cdot\text{noiseFloorG}, 0.005)), \log_{10}(\max(g_{\text{free}}(255), 1.5))]$ × 5 $\beta \in [1.5, 2.2, 3.0, 4.0, 5.5]$ stored in a pre-allocated `DoubleArray(300)`.
   * Gaussian prior in $\alpha$ ($\sigma = 0.65$) centered at $\log_{10}(0.12)$ (hallux) or $\log_{10}(0.03)$ (fingertip demo); uniform in $\beta$.
   * `update(measuredDeliveredG, feltYes)` updates posterior with **measured** $x_t = \log_{10}(g_{\text{meas}})$ using Weibull $\Psi(x;\alpha,\beta,\gamma,\lambda)$ ($\lambda = 0.03$).
   * `nextCmdAmp(realTrialNumber)`: Trial 1 warm-up at `lutGToAmp(0.60 * g_free(255))`; subsequent trials minimize $\mathbb{E}[H \mid x]$ over 40 log-spaced candidates above `deadzoneAmpMin` using a pre-computed `40 × 300` $\Psi$ table (`< 0.5 ms`).
   * `onShamFailed(fp, total)`: updates $\gamma = (\text{FP}+0.5)/(\text{total}+5.0)$, rebuilds the `40 × 300` table, and replays stored real-trial likelihoods from the pre-allocated log.
   * `posteriorMeanLogG()`, `posteriorSdLogG()`, `credibleIntervalLogG()` (2.5th & 97.5th percentiles), `marginalAlpha()`, `shouldStop()`.
2. **`ShamScheduler.kt` & `SensoryExamSession.kt`:**
   * `SplitMix64` deterministic sham placement: 3 shams (hallux: `{3..5}`, `{7..10}`, `{11..14}`, non-adjacent) or 2 shams (demo: `{3..4}`, `{6..8}`).
   * Passed sham leaves posterior, $\gamma$, and log bit-identical.
   * Tracks `aboveDeviceRange` (`>= 3` missed `cmdAmp=255` trials with 0 hits), `reliabilityGrade`, ISO dB, `estimatedDisplacementUm`, `provisionalVeqv`, and 95% CI.

### Phase 4 — EO+EC Romberg Balance (`FR-04`), Intake (`FR-05`), Fusion (`FR-06`) & Canonical FHIR (`FR-07`)
**Goal:** Complete balance posturography, intake scoring, deterministic clinical firewall, and canonical export builders.

1. **`RombergEngine.kt` (`FR-04`):**
   * Supports both single-phase analysis (`analyzePhase(ring, startNs)`) and paired **EO + EC Romberg** (`analyzePaired(ring, eoStartNs, ecStartNs)`).
   * Per phase: linearly resamples accel + gyro onto `50 Hz` uniform grid (`750` samples, discards first `1.0 s` → `700` samples), runs **Madgwick quaternion filter** ($\beta = 0.041, dt = 0.02\text{ s}$), extracts $\theta_{\text{AP}}, \theta_{\text{ML}}$, smooths with 5 Hz zero-phase Butterworth, computes $A_{95}$ (`deg²`), path velocity (`deg/s`), 3-band PSD (`[0.1, 0.5)`, `[0.5, 2.0)`, `[2.0, 5.0]` Hz), and Stability Score $S \in [0, 100]$.
   * Computes **Romberg Ratio** ($R_{\text{Romberg}} = \text{RMS}_{\text{EC}} / \max(\text{RMS}_{\text{EO}}, 10^{-4})$ and $R_{\text{Area}}$).
   * Live safety check: `deviationFromStartDeg() > 25f` or acceleration spike `> 2.5f * 9.80665f` triggers immediate abort.
2. **`IdrsCalculator.kt` & `DnsSymptomChecker.kt` (`FR-05`):**
   * Exact MDRF IDRS scoring (Age, Sex-specific Waist cm/in, Activity, Family History; `<30 LOW`, `30–50 MODERATE`, `>=60 HIGH`).
   * Validation gates: `18 <= ageYears <= 120`, `40.0 <= waistCm <= 200.0`.
   * `DnsSymptomChecker.hasAnyActiveSymptom(dns)` returning true if any of the 4 DNS toggles (`hasNumbness`, `hasTingling`, `hasBurningOrNightPain`, `hasActiveFootSore`) is set.
3. **`ClinicalFusion.kt` (`FR-06`):**
   * Pure function `evaluate(inputs, nowMs)` computing IWGDF-aligned `RiskTier` (`TIER_0`–`TIER_3`) and sorted alphabetical flags: `BALANCE_WITHOUT_SENSORY_LOSS`, `HIGH_IDRS_UNDIAGNOSED`, `LOW_CATCH_HONESTY`, `OVER_CEILING_ELEVATED_RISK`, `PROGRESSIVE_DRIFT`, `SYMPTOM_OVERRIDE_REVIEW`.
4. **`CanonicalJson.kt` & `FhirBundleBuilder.kt` (`FR-07`):**
   * Deterministic canonical JSON serialization + SHA-256 hex checksum.
   * Minified FHIR R4 `Bundle` JSON string containing `Observation` entries for SVPT (`g RMS`, `dB`, `μm`, `V-eqv`), Romberg (`EO`, `EC`, `Romberg Ratio`, `Stability %`), IDRS, DNS flags, and SHA-256 identifier.

### Phase 5 — Comprehensive JVM Unit, Monte Carlo & Zero-Alloc Verification
Write and execute all `:core-dsp` test suites before merging `SYNC-1`:

* **`CalibratorAndFftTest.kt` (`UT-CAL-01..08`):** Synthetic 160 Hz + $1g$ + jitter locks $160 \pm 2\text{ Hz}$; median $\Delta t$ ignores outlier; `gyroRms > 1.5` returns `Retry("CAL_MOTION")`; PAVA resolves non-monotonic pair + `1e-6` ramp; `deadzoneAmpMin` picks `SNR >= 6 dB`; Nyquist alias-edge triggers `WARN_ALIAS_EDGE`.
* **`ContactGuardTest.kt` (`UT-CG-01..08`):** 4-state priority order; 6 Hz tremor (`0.099 g`) triggers `MOTION_ARTIFACT`; 170 Hz motor vibration (`0.30 g`) rejected by 3–12 Hz cascade; $\Delta\theta = 8.57^\circ$ aborts; sham trials bypass damping.
* **`QuestPlusEngineTest.kt` (`UT-QP-01..10` & `MC-QP-01..05`):**
  * `UT-QP`: Likelihood evaluated at *measured* `log10(g_meas)`; entropy selector picks max info gain; passed sham leaves posterior bit-identical; failed sham updates $\gamma$ and replays trials; `cmdAmp = 255` missed $3\times$ sets `aboveDeviceRange = true`; `V-eqv` & 95% CI match analytic reference.
  * `MC-QP` (1,000 virtual patients, `seed = 20261217`, $\pm 20\%$ pressure variation): asserts median error $\le 0.06\ \log_{10}(g)$, $\ge 95\%$ chronic guesser detection, $100\%$ insensate detection ($\ge 25\text{ V-eqv}$ at $g_{\text{free}}(255) \ge 0.45g$), and writes `build/reports/mc_report.json`.
* **`RombergAndFusionTest.kt` (`UT-RB-01..08`, `UT-IDRS-01..08`, `UT-FUS-01..10`, `UT-QR-01..04`):**
  * Static 35° tilt → $A_{95} = 0.000$; 1 Hz elliptical sway → $A_{95} = 18.82 \pm 0.5\text{ deg}^2$ & `psdProprioceptivePct > 99%`; PSD bands sum to $100 \pm 0.1\%$; paired EO+EC Romberg Ratio matches analytic expectation; `> 25°` tilt aborts.
  * Exhaustive 108 IDRS combinations; exhaustive 32-row IWGDF truth table; `SYMPTOM_OVERRIDE_REVIEW` overrides green `V-eqv < 15`; 6-month `PROGRESSIVE_DRIFT`; FHIR R4 canonical SHA-256 stability.
* **Zero-Allocation & Latency Gate (`RP-HIL-08`):** `ThreadMXBean.getThreadAllocatedBytes == 0` inside `ContactGuard`, `QuestPlusEngine`, and `RombergEngine` step loops, and `< 0.5 ms` per trial update.

**Run Verification Commands:**
```bash
cd android-app
./gradlew :core-dsp:check :core-dsp:slowTest
cd ..
./scripts/grep_forbidden_claims.sh .
```

> ### 🚀 MERGE ACTION — SYNC-1 (UNBLOCKING TEAMMATES)
> Once `:core-dsp:check`, `:core-dsp:slowTest`, and `grep_forbidden_claims.sh` pass with 0 failures:
> 1. Push `feat/core-dsp` and open a Pull Request into `main`.
> 2. **Notify Member B (`feat/sensors-replay`) and Member C (`feat/ui-vault-ai`)** that **`SYNC-1` is merged** so they can pull `main` and begin their Phase 2 integration work.

---

### Phase 6 — Post-`SYNC-2` HIL Verification
> ### ⛔ HARD STOP — SYNC-2 REQUIRED
> After `SYNC-1`, wait for Member B (`feat/sensors-replay`) to merge `test-fixtures/*.csv`, tuned `ContactGuardConfig`, and `FixtureReplayTest.kt` into `main`.
>
> **If `test-fixtures/` is not yet on `main`:** Do **NOT** synthesize fake CSVs to pass `RP-HIL-01..07`. Notify the user: *"Waiting on SYNC-2 from Member B (`feat/sensors-replay`) for real physical-phone CSV traces."*

Once `SYNC-2` is merged into `main`, run `git fetch origin && git merge origin/main` and verify:
```bash
cd android-app
./gradlew :core-dsp:check :core-dsp:slowTest
```
Confirm all `UT-*`, `MC-QP-*`, and `RP-HIL-01..08` tests pass on real physical-phone traces.
