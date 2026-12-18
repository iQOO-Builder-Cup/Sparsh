# Sparsh — The Pocket Biothesiometer & Postural Balance Screener
## Product Requirements Document (PRD)

> **Screening Disclaimer:** Blood tests diagnose diabetes. Sparsh is an offline preventive screening and longitudinal trend tool for vibrotactile sensitivity and postural balance — **not** a clinical diagnosis. For unscreened adults, Sparsh combines India's validated MDRF IDRS risk score with objective screening metrics to prompt confirmatory HbA1c testing and physician foot exams.

---

## 1. Document Control & Executive Overview

| Field | Value |
| :--- | :--- |
| **Product Name** | Sparsh — The Pocket Biothesiometer & Postural Balance Screener |
| **Version** | `1.0` (Standalone Build Baseline) |
| **Domain & Track** | HealthTech · Offline On-Device AI & Flagship Mobile Hardware |
| **Locked Tech Stack** | 100% Pure Kotlin + Jetpack Compose (Material 3) + Room SQLite + ZXing + Android `PdfDocument` + `LiteRT-LM` (`Gemma 3n E2B` optional sideload) |
| **ML Training Required** | **Zero** (`0` Python training pipelines, `0` custom `.tflite` models) |
| **Network & Camera Posture** | **100% Offline** · `0 Bytes` cloud egress · `INTERNET`, `ACCESS_NETWORK_STATE`, and `CAMERA` permissions completely absent from APK |
| **Target Hardware** | Android 10–16/17 (`minSdk = 29`, `targetSdk = 36`, `compileSdk = 36`, `arm64-v8a`), LRA haptic motor + $\ge 100\text{ Hz}$ IMU ($\ge 350\text{ Hz}$ optimal); flagship target **iQOO 16** |

### 1.1 Clinical Motivation & Epidemiology
Per the **ICMR-INDIAB** national study (*The Lancet Diabetes & Endocrinology*, 2023), India has **101 million adults living with diabetes** (11.4%) and **136 million with prediabetes** (15.3%), with over half remaining unscreened for nerve loss. According to the **International Working Group on the Diabetic Foot (IWGDF)**, **15–25%** of diabetic patients develop a foot ulcer in their lifetime, driving ~80% of all non-traumatic lower-limb amputations (~100,000/year in India)—yet up to **85% are preventable** with early large-fiber sensory detection.

Hospital electromagnetic biothesiometers catch large-fiber sensory loss years before ulceration, but cost **₹15,000–₹80,000** and remain locked inside specialty clinics. **Sparsh** repurposes hardware already built into modern Android smartphones—the **Linear Resonant Actuator (LRA)**, **high-rate 6-axis MEMS IMU (accelerometer + gyroscope)**, and **optional on-device LLM**—into an **80–95 second, ₹0-extra-hardware, 100%-offline** neuropathy and postural-balance screener.

### 1.2 Scientific Grounding
1. **Stanford CHARM Lab Clinical Anchor — Adenekan et al. (*Journal of Diabetes Science and Technology*, 2026; *IEEE Trans. Haptics* & *IEEE Haptics Symposium*, 2024):**
   * Validated patient-operated Smartphone Vibration Perception Thresholds (SVPT) ($N = 71$ recruited, $N = 68$ analyzed) against the 64 Hz Rydel-Seiffer tuning fork (RSTF) and 10 g monofilament.
   * **Critical Frequency Finding:** Low-frequency SVPT (**80 Hz**) achieved **ROC AUC = 0.86** (95% CI $[0.75, 0.97]$, $p \le 0.001$; **100% sensitivity, 67% specificity**) and tracked clinical DPN risk markers in adults aged 50–70 (Adjusted $R^2 = 0.313$). High-frequency **230 Hz** achieved only **ROC AUC = 0.67** (100% sensitivity, 55% specificity) and did not explain clinical variance.
   * **Age Floor & Ceiling Effects:** Identified a floor effect under age 50 (uniformly low thresholds) and ceiling saturation above age 69 (`over`). Sparsh addresses the floor effect via **6-month longitudinal personal-baseline drift tracking** and the ceiling effect via explicit `aboveDeviceRange` (`OVER_CEILING`) flagging.
   * **Dual-Path Android Frequency Strategy:** Path A drives **100–120 Hz** directly via `WaveformEnvelopeBuilder` on Android 16/17+ devices exposing Factory Output Acceleration Maps (FOAM) with $\ge 0.8g$ output; Path B falls back to calibrated native LRA resonance (~150–170 Hz, significantly closer to hospital 100–120 Hz probes than 230 Hz) and logs the exact FFT-measured frequency $f_0$ on every report.
2. **ISO 13091-1 / 13091-2 & Pacinian Acceleration Invariance (Bolanowski et al., 1988; Morioka & Griffin, 2005):** Across 60–250 Hz, Pacinian acceleration threshold is broadly frequency-invariant, allowing closed-loop IMU acceleration ($g_{\text{rms}}$ / $\text{m/s}^2$) and ISO dB ($20\log_{10}(a_{\text{rms}}/10^{-6})$) to serve as device-invariant physical units alongside provisional 100 Hz Horwell equivalent voltage (`V-eqv`, Young et al., *Diabetes Care*, 1994).
3. **Physics-Coupled Bayesian QUEST+ (Watson, 2017):** Replaces coarse fixed-step staircases with a 300-cell Weibull posterior updated using *IMU-measured* delivered acceleration rather than nominal command amplitude, cutting threshold variance and yielding a true 95% credible interval in 12–16 trials.
4. **Postural Sway & Romberg Ratio (Mancini et al., *ISway*, 2012):** Quantifies large-fiber proprioceptive loss via 15 s Eyes-Open + 15 s Eyes-Closed stance using orientation-compensated Madgwick quaternion filtering, 95% sway ellipse area, path velocity, 3-band spectral power, and the self-normalizing **Romberg Ratio**.
5. **MDRF Indian Diabetes Risk Score (Mohan et al.):** 4-question validated Indian screening score (0–100) that routes unscreened high-risk adults to confirmatory HbA1c / blood glucose testing.

### 1.3 Product Principles (`P-1`–`P-7`)

| ID | Principle | Enforcement Mechanism |
| :--- | :--- | :--- |
| `P-1` | **Offline by construction** | `INTERNET` & `ACCESS_NETWORK_STATE` stripped via `tools:node="remove"`; `TrafficStats` `0 B` counter in HUD |
| `P-2` | **Physics before guesswork** | Calibration, contact guard, QUEST+, Romberg, IDRS, and `ClinicalFusion` are 100% deterministic pure Kotlin |
| `P-3` | **Deterministic clinical logic** | All scores, tiers, and flags are computed in `ClinicalFusion` before any LLM loads; `ScreeningReport` numeric fields are immutable |
| `P-4` | **Honest labels & uncertainty** | Raw physical units (`g RMS`, `μm`, `dB`, `f0`) and 95% credible intervals printed beside every `V-eqv` index |
| `P-5` | **Assistive & bilingual** | $\ge 56\text{ dp}$ touch targets, Volume-key answers, optional offline `"Haan/Nahi"` voice cues, Hindi (Devanagari) UI & offline TTS |
| `P-6` | **Stage-verifiable** | Judge Telemetry HUD, 60-second Hardware Self-Check JSON, and deterministic CSV Replay Mode |
| `P-7` | **Single-stack simplicity** | Pure Kotlin modules, zero native C++/Rust compilation, zero Python ML training, strict 2-phase memory barrier |

---

## 2. Clinical Copy Guide & Medical Safety Invariants

### 2.1 Non-Negotiable Medical Safety Invariants
1. **Deterministic Math Only:** No generative model ever computes, modifies, or overrides a threshold (`g RMS`, `dB`, `μm`, `provisionalVeqv`), Romberg Ratio, Stability %, IDRS, or IWGDF Risk Tier.
2. **DNS Symptom-Override Invariant:** If a patient reports any active **Diabetic Neuropathy Symptom (DNS)**—numbness, tingling/pins-and-needles, burning/night pain, or an unhealed foot sore/blister—`ClinicalFusion` deterministically emits `SYMPTOM_OVERRIDE_REVIEW` and prompts physician evaluation, even when `provisionalVeqv < 15.0`.
3. **No False-Negative Capping (`OVER_CEILING`):** If maximum motor output (`cmdAmp = 255`) is missed $\ge 3$ times with 0 hits (`aboveDeviceRange`), Sparsh never caps the reading as normal; it flags `OVER_CEILING_ELEVATED_RISK` (or `INCOMPLETE` if `deviceMaxVeqv < 15`).
4. **Earphone-Only Acoustic Masking:** Pink-noise masking to prevent patients with numb feet from *hearing* high-drive LRA buzz is played **only** when wired or Bluetooth earphones are detected (`AudioManager.getDevices(GET_DEVICES_OUTPUTS)`), and is **never** played through the phone loudspeaker (which would mechanically vibrate the chassis and corrupt IMU readings).

### 2.2 Clinical Copy Guide ("Say This / Never Say This")

| # | Context | Say This | Never Say This |
| :-: | :--- | :--- | :--- |
| 1 | Product identity | "Offline preventive screening and longitudinal trend tool" | "detects diabetes", "diagnoses diabetes" |
| 2 | Nerve axis | "Screens vibrotactile sensitivity (vibration perception threshold)" | "diagnoses neuropathy" |
| 3 | Blood sugar | "Blood tests diagnose diabetes; a high MDRF IDRS score prompts a confirmatory HbA1c test" | "bloodless glucose", "mg/dL", "camera HbA1c %" |
| 4 | V-eqv index | "Unvalidated provisional V-eqv index; raw threshold shown in g RMS & μm" | "biothesiometer-equivalent voltage", "clinically validated VPT" |
| 5 | Balance | "Balance screening snapshot — not a fall-risk diagnosis" | "fall diagnosis", "vestibular diagnosis" |
| 6 | Risk tier | "IWGDF-aligned screening tier — confirm with clinician ABI and 10 g monofilament" | "IWGDF risk diagnosis", "PAD measured by phone" |
| 7 | AI assistant | "Offline assistant that explains already-verified results in plain language" | "AI doctor", "AI diagnosis", any medicine name with a dose |
| 8 | Privacy | "0 bytes leave the phone; the app has no INTERNET permission" | "secure cloud backup", "synced to server" |

---

## 3. User Personas, End-to-End Journeys & Screen Map (`SCR-01`–`SCR-09`)

### 3.1 Target Personas
* **Home Patient (e.g., Ramesh, 58, T2DM):** Needs a 90-second monthly home check without bending down (Floor-Rest Mode, Volume keys / voice answers, $\ge 56\text{ dp}$ buttons, Hindi TTS).
* **Remote Caregiver (e.g., Ananya, 32):** Wants to monitor an elderly parent's 6-month trend via self-contained A4 PDF + offline QR without uploading health data to any server.
* **Clinic Nurse / ASHA / CHO Worker (e.g., Priya, 26):** Needs multi-profile offline screening, 24 h cached calibration, and instant A4 PDF handover before the doctor's cabin.
* **Technical Judge:** Verifies `0 B` network egress in Airplane Mode, triggers `OVER_DAMPED` / `FREE_AIR` / `0% Sham` guards live in 30 s Fingertip Demo Mode, and inspects the Telemetry HUD + 60s Self-Check.

### 3.2 End-to-End User Journey & Time Budget

```mermaid
flowchart TD
    START(["Launch (100% Offline)"]) --> GATE{"SCR-01: Hardware Gate<br/>(LRA + >=100 Hz IMU + RAM)"}
    GATE -->|"hasAmplitudeControl = true"| INTAKE["SCR-02: Intake (~15s)<br/>MDRF IDRS + 4 Foot History + 4 DNS Symptoms"]
    GATE -->|"hasAmplitudeControl = false (ERM)"| ERM["Graceful Guard: SVPT Disabled<br/>IDRS + Romberg Balance Active"]

    INTAKE --> CAL["SCR-03: 2.2s LRA-IMU Calibration<br/>(Cached 24h; Locks f* + Deadzone + LUT)"]
    CAL --> QUEST["SCR-04: QUEST+ Vibration Exam<br/>(500ms Pulses · Physics Contact Guard + 0% Sham)"]
    QUEST -->|"Damping r < 0.45 / Motion"| PAUSE["Auto-Pause & Discard Trial<br/>Re-queue Same Intensity"]
    PAUSE --> QUEST
    QUEST -->|"Complete (12-16 Real + 3 Sham)"| ROM["SCR-05: Guided Romberg Balance<br/>(15s Eyes-Open + 15s Eyes-Closed; or Skip)"]
    ERM --> ROM

    ROM --> BARRIER["Phase A -> B Memory Barrier<br/>(Unregister IMU & LRA -> ClinicalFusion)"]
    BARRIER --> RES["SCR-06: 3-Ring Results + 6-Month Drift<br/>+ Bilingual AI Co-Pilot (Templates / Gemma 3n E2B)"]
    RES --> PDF["SCR-07: 1-Page A4 Doctor PDF + FHIR R4 QR"]
```

| Stage | Screen | Full Screening Budget | 30s Fingertip Demo Budget |
| :--- | :--- | :---: | :---: |
| Intake | `SCR-02` | $\le 15\text{ s}$ first visit ($\le 5\text{ s}$ repeat) | Skipped |
| Calibration | `SCR-03` | `2.2 s` (`0 s` if cached `< 24 h`) | Same |
| Sensory Exam | `SCR-04` | `35–45 s` (12–16 real + 3 sham) | `22–26 s` (8–10 real + 2 sham) |
| Romberg Balance | `SCR-05` | `~35 s` (15 s EO + 15 s EC + countdowns) | Skipped (or 15 s EC Quick-Demo) |
| Fusion & Co-Pilot | `SCR-06` | `1.5 s` barrier + streamed plan | `1.5 s` barrier |
| **Total Sensing Time** | | **~75–95 s** | **~25–30 s** |

### 3.3 Screen Catalogue (`SCR-01`–`SCR-09`)
* **`SCR-01` Home & Hardware Gate:** Profile selector (`+ Add`), Posture picker (**Floor-Rest Home Mode** vs. **30s Fingertip Stage Demo**), EN/HI language toggle, earphone masking status badge, and Hardware Capability Gate (`LRA` vs. `ERM` guard).
* **`SCR-02` Intake:** 4 MDRF IDRS selectors (cm/in toggle), 4 IWGDF foot-history checkboxes, and 4 DNS symptom override toggles.
* **`SCR-03` Calibration:** 2.2 s sweep progress ring, live $f_s$ (Hz), locked $f^*$ (Hz), deadzone badge, and calibration LUT preview.
* **`SCR-04` QUEST+ Sensory Exam:** Live contact-ratio meter ($r$), sham/trial progress, large `YES, FELT IT` / `NO, DIDN'T FEEL` buttons ($\ge 56\text{ dp}$), Volume Up/Down listener, optional offline voice `"Haan/Nahi"`, and live posterior curve.
* **`SCR-05` Romberg Balance:** Safety instruction (*"Stand beside wall or sturdy chair"*), 3-2-1 countdown, **15 s Eyes-Open** → chime → **15 s Eyes-Closed** → chime, live sway dot, and `Skip (Cannot Stand Safely)` button.
* **`SCR-06` Results & Offline Co-Pilot:** 3-Ring Dashboard (Ring 1 Sensitivity `V-eqv` + raw `g RMS`/`μm`, Ring 2 Balance Stability % + **Romberg Ratio**, Ring 3 Catch Honesty %), deterministic flags, 6-month drift sparkline, bilingual Care Plan + `🔊 Read Aloud` offline TTS + optional Q&A.
* **`SCR-07` A4 PDF & QR Export:** 1-page A4 vector preview, SHA-256 verification badge, system share sheet (WhatsApp/Print/Files).
* **`SCR-08` Judge Telemetry HUD (`⚡ HUD`):** Live `fs`, `f*`, `a_rms`, `TrafficStats` (`0 B TX / 0 B RX`), RAM PSS, `PowerManager` thermal headroom, and 60-second Hardware Self-Check JSON export.
* **`SCR-09` Hidden Trace Collector:** Opened via 5× tap on version string in Settings; records labeled raw IMU/haptic CSV traces to app storage for Replay Mode and HIL tests.

---

## 4. Functional Requirements (`FR-01`–`FR-09`)

### `FR-01`: Closed-Loop 2.2 s LRA–IMU Self-Calibration
* **Driver Selection:**
  * *Path A (API $\ge 36$ PWLE):* When `Vibrator.areEnvelopeEffectsSupported() == true` and `getFrequencyProfile()` reports $\ge 0.8g$ at 100–120 Hz, drive **110 Hz** via `WaveformEnvelopeBuilder` (15 ms ramp-in, plateau, 15 ms ramp-out).
  * *Path B (Resonant Fallback):* Drive native LRA resonance via `VibrationEffect.createWaveform` (amplitudes 1–255).
* **Sweep Timeline (`2,220 ms`):** `200 ms` quiet pre-roll + 8 slots (`[0, 20, 45, 80, 120, 165, 210, 255]`, `140 ms` ON + `100 ms` OFF) + `100 ms` post-roll. Middle `100 ms` (`+20 ms` to `+120 ms`) analyzed per slot.
* **DSP Pipeline (`Calibrator.analyze`):**
  1. `fs = 1e9 / median(Δt_ns)` via in-place sort; `imuJitterMs = IQR(Δt_ns) / 1e6`. Gate: `fs < 100 Hz` → `Unavailable("CAL_LOW_IMU_RATE")`; `100 <= fs < 350` → warning `IMU_RATE_BELOW_OPTIMAL`.
  2. `gyroRms = sqrt(mean(gx² + gy² + gz²))`; `> 1.5 rad/s` → `Retry("CAL_MOTION")` (max 3 auto-retries).
  3. Compute Hann-windowed radix-2 FFT power spectra $P_i(k)$ ($N = 256$); differential lock $\Delta P(k) = \max(P_{255}(k) - P_0(k), 0)$ for $k \in [k_{\min}, N/2]$; $k^* = \arg\max \Delta P(k)$; $f^* = k^* \cdot f_s / N$.
  4. Parseval band energy $E_i$ over $[k^* - h, k^* + h]$ ($\pm 3$ native bins); `noiseFloorG = sqrt(E_0)`; $g_{\text{free}}(a_i) = \sqrt{\max(E_i - E_0, 0)}$. Gate: $g_{\text{free}}(255) < 0.05g$ → `Retry("CAL_WEAK_ACTUATOR")`.
  5. **Monotone LUT:** Pool Adjacent Violators Algorithm (PAVA) + `i * 1e-6` ramp for strict invertibility (`lutAmpToG`, `lutGToAmp`).
  6. **Deadzone & Linearity:** `deadzoneAmpMin` = lowest amplitude with $\text{SNR}_{\text{dB}} = 20\log_{10}(g_{\text{free}}(a)/\text{noiseFloorG}) \ge 6.0\text{ dB}$ where all higher amplitudes also satisfy it. OLS `fitR2` over amplitudes $\ge \text{deadzoneAmpMin}$ (`< 0.90` → warning `LOW_LINEARITY`).
  7. **Nyquist Alias-Edge Rule:** If $f_s/2 - f^* < 15\text{ Hz}$ or $f^* < 28\text{ Hz}$, re-run once (Path A: shift frequency $\pm 20\text{ Hz}$ within $[130, 230]\text{ Hz}$; Path B: re-register IMU with 25% longer sampling period). Cached in Room for 24 h.

### `FR-02`: Device-Invariant Physics Ratio Contact & Damping Guard
* **Pulse & Sub-Windows:** `500 ms` pulse; analyze three `100 ms` steady-state sub-windows (`+100, +200, +300 ms`) at locked bin $k^*$:
  $$g_{\text{meas}} = \sqrt{\max\!\left(\frac{1}{3}\sum_{j=1}^{3} E_{\text{band},j} - E_0,\; 0\right)}, \qquad g_{\text{ref}} = \text{lutAmpToG}(\text{cmdAmp}), \qquad r = \frac{g_{\text{meas}}}{\max(g_{\text{ref}}, 10^{-4})}$$
* **Motion Features (`250 ms` pre-pulse & `500 ms` pulse):** `gyroRms` (`rad/s`), `tremorG` (each accel axis through 2nd-order RBJ biquad cascade: 3 Hz HP + 12 Hz LP, $Q = 0.7071$, immune to 170 Hz motor vibration), `tiltDeltaDeg` (angle between pre-pulse and pulse mean gravity vectors), and pre-pulse `microG`.
* **4-State Classifier (first match wins):**
  0. Any non-finite feature → `MOTION_ARTIFACT` (discard).
  1. `gyroRms > 0.35 rad/s` or `tremorG > 0.08 g` or `tiltDeltaDeg > 8°` → `MOTION_ARTIFACT` (discard, wait `800 ms` steady).
  2. `isSham` or `cmdAmp < deadzoneAmpMin` → `OPTIMAL_LIGHT_TOUCH`.
  3. `r < 0.45` → `OVER_DAMPED` (discard, auto-pause, prompt lighter corner touch, resume on `Ready`).
  4. `cmdAmp >= deadzoneAmpMin + 20` and `r > 0.94` and `microG < freeAirMicroMaxG` → `FREE_AIR_NO_CONTACT` (discard; warn after 2 consecutive).
  5. Otherwise (`0.45 <= r <= 0.94`) → `OPTIMAL_LIGHT_TOUCH` (passes $g_{\text{meas}}$ to `FR-03`).
* **Max Rejections:** $> 10$ rejected trials in one exam terminates cleanly with `reliabilityGrade = INCOMPLETE`.

### `FR-03`: Physics-Coupled Bayesian QUEST+ & 0% Sham Catch Trials
* **Psychometric Model:** Weibull in log space with $x = \log_{10}(g_{\text{meas}})$, $\lambda = 0.03$, $\gamma_0 = 0.05$:
  $$\Psi(x;\alpha,\beta,\gamma,\lambda)=\gamma+(1-\gamma-\lambda)\left(1-\exp\!\left(-10^{\beta(x-\alpha)}\right)\right)$$
* **300-Cell Grid & Prior:** 60 evenly spaced $\alpha$ from $\log_{10}(\max(1.5\cdot\text{noiseFloorG}, 0.005))$ to $\log_{10}(\max(g_{\text{free}}(255), 1.5))$ × 5 $\beta \in [1.5, 2.2, 3.0, 4.0, 5.5]$. Gaussian prior in $\alpha$ ($\sigma = 0.65$) centered at $\log_{10}(0.12)$ (hallux) or $\log_{10}(0.03)$ (fingertip demo).
* **Update & Selection:** Updates posterior $P_t(\alpha,\beta)$ using **IMU-measured** $x_t = \log_{10}(g_{\text{meas}})$. Trial 1 warm-up fires at $0.60 \cdot g_{\text{free}}(255)$. Subsequent trials select the candidate amplitude (from 40 log-spaced candidates above `deadzoneAmpMin`) minimizing expected posterior entropy $\mathbb{E}[H \mid x]$.
* **Stopping Rule:** Stops when `activeTrials >= minTrials` (12 hallux / 8 demo) and $\text{sd}(\alpha) \le 0.12$, or at `maxTrials` (16 hallux / 10 demo). Response window: `6 s` (`600–1100 ms` random ITI).
* **Sham Catch Trials (`SplitMix64`):** 3 shams (hallux, one each in `{3..5}`, `{7..10}`, `{11..14}`, never adjacent) or 2 shams (demo, `{3..4}`, `{6..8}`). Passed sham leaves posterior, $\gamma$, and log bit-identical. Failed sham sets $\gamma = (\text{FP} + 0.5) / (\text{shamTotal} + 5.0)$ and replays stored real-trial likelihoods. `catchHonestyPct < 70` → `UNRELIABLE_RETEST_ADVISED`.
* **Outputs & Ceiling:**
  $$g_{\text{th}} = 10^{\hat\alpha},\quad a_{\text{peak}} = g_{\text{th}}\cdot 9.80665\cdot\sqrt{2},\quad d_{\mu\text{m}} = \frac{a_{\text{peak}}}{(2\pi f_{\text{est}})^2}\times 10^6,\quad V_{\text{eqv}} = \min\!\left(50,\sqrt{d_{\mu\text{m}}/0.0102}\right)$$
  Also computes ISO dB ($L_a = 20\log_{10}(g_{\text{th}}\cdot 9.80665 / 10^{-6})$) and 95% credible intervals. `aboveDeviceRange` is true if `cmdAmp = 255` is missed $\ge 3$ times with 0 hits → `OVER_CEILING_ELEVATED_RISK` (or `INCOMPLETE` if `deviceMaxVeqv < 15`).

### `FR-04`: Guided EO + EC Romberg Balance Engine
* **Protocol:** **15.0 s Eyes-Open (EO)** + **15.0 s Eyes-Closed (EC)** standing with feet together beside a wall/chair, phone held flat against sternum (`15 s EC Quick-Demo` and `Skip` available). First `1.0 s` of each phase discarded.
* **Safety Abort:** Immediate stop if tilt from initial gravity exceeds `25°` or acceleration spike exceeds `2.5 m/s²`.
* **DSP Pipeline (run identically on EO and EC):**
  1. Linearly resample accel + gyro onto `50 Hz` uniform grid (`700` samples after `1.0 s` discard).
  2. **Madgwick Quaternion Filter** ($\beta = 0.041$, $dt = 0.02\text{ s}$) fuses gyro + accel without magnetometer interference to extract gravity direction $v$ and sway angles $\theta_{\text{AP}} = \text{atan2}(v_z, v_y)$, $\theta_{\text{ML}} = \text{atan2}(v_x, v_y)$ in degrees.
  3. 5 Hz zero-phase 2nd-order Butterworth low-pass (`filtfilt`) + mean-centering.
  4. **Metrics:** 95% confidence ellipse area $A_{95} = \pi \cdot 5.991 \sqrt{\max(\lambda_1\lambda_2, 0)}$ (`deg²`), path velocity (`deg/s`), 3-band PSD (`Visual [0.1, 0.5) Hz`, `Proprioceptive [0.5, 2.0) Hz`, `Tremor [2.0, 5.0] Hz`), and Stability Score $S = \text{round}(100\cdot\exp(-[(\ln(1+A_{95})/2.573)^2 + (\max(v-2.0,0)/8.0)^2]))$.
  5. **Romberg Ratio:** $R_{\text{Romberg}} = \text{RMS}_{\text{sway, EC}} / \max(\text{RMS}_{\text{sway, EO}}, 10^{-4})$ (and $R_{\text{Area}} = A_{95,\text{EC}} / \max(A_{95,\text{EO}}, 10^{-4})$).

### `FR-05`: Intake — MDRF IDRS + Foot History + DNS Symptom Override
* **MDRF IDRS (0–100):**
  * Age: `<35` (0), `35–49` (20), `>=50` (30)
  * Waist (cm; inches $\times 2.54$): Men `<90` / Women `<80` (0); Men `90–99.99` / Women `80–89.99` (10); Men `>=100` / Women `>=90` (20)
  * Activity: Vigorous (0), Moderate (10), Mild (20), Sedentary (30)
  * Family History: Neither (0), One parent (10), Both parents (20)
  * Bands: `<30 LOW`, `30–50 MODERATE`, `>=60 HIGH`.
* **4 IWGDF Foot-History Checkboxes:** `hasKnownPadOrClaudication`, `hasVisibleFootDeformity`, `hasPriorUlcerOrAmputation`, `hasEndStageRenalDisease`.
* **4 DNS Symptom Override Toggles:** `hasNumbness`, `hasTingling`, `hasBurningOrNightPain`, `hasActiveFootSore`.

### `FR-06`: Deterministic Clinical Safety Firewall (`ClinicalFusion`)
* Pure function `ClinicalFusion.evaluate(inputs, nowMs)` with zero I/O or randomness.
* **IWGDF-Aligned Tiers (first match):**
  1. (`lopsProxy` or `PAD`) and (`priorUlcer` or `ESRD`) → `TIER_3_HIGH` (1–3 months)
  2. $\ge 2$ of {`lopsProxy`, `PAD`, `deformity`} → `TIER_2_MODERATE` (3–6 months)
  3. `lopsProxy` or `PAD` → `TIER_1_LOW` (6–12 months)
  4. Otherwise → `TIER_0_VERY_LOW` (12 months, or 6 months if `borderlineSensory` `15.0–24.99 V-eqv`)
  *(where `lopsProxy` = reliable hallux `provisionalVeqv >= 25.0f` or `aboveDeviceRange` with `deviceMaxVeqv >= 15.0f`).*
* **Deterministic Flags (sorted alphabetically):**
  * `BALANCE_WITHOUT_SENSORY_LOSS`: `!lopsProxy && (balanceStabilityPct < 60 || rombergRatio >= 1.8f)`
  * `HIGH_IDRS_UNDIAGNOSED`: `!isKnownDiabetic && idrsScore >= 60`
  * `LOW_CATCH_HONESTY`: `shamTotal > 0 && catchHonestyPct < 70`
  * `OVER_CEILING_ELEVATED_RISK`: `aboveDeviceRange == true`
  * `PROGRESSIVE_DRIFT`: $\ge 3$ reliable hallux exams in $\le 183$ days with `currentVeqv - oldestVeqv >= 3.0f`
  * `SYMPTOM_OVERRIDE_REVIEW`: any of the 4 DNS symptom toggles is `true` (forces physician review banner regardless of green vibration score).

### `FR-07`: Local Vault, 6-Month Drift, A4 PDF & Offline FHIR R4 QR
* **Room SQLite v1:** Stores `PatientProfile`, `CalibrationProfile` (24 h TTL), and `ScreeningReportEntity`. `ReportDao` enforces **zero `@Update` methods** on numeric/tier columns (`SAF-08`). Includes toggleable 5-visit watermarked sample history seeder.
* **1-Page A4 Vector PDF:** Bundled Noto Sans Devanagari font; displays 3 rings, raw `g RMS` / `μm` / `dB` / $f^*$, Romberg Ratio, acoustic masking state, DNS symptoms, 6-month trend sparkline, deterministic flags, and SHA-256 checksum.
* **Offline FHIR R4 QR:** Minified FHIR R4 `Bundle` compressed with `zlib` (level 9) → RFC 9285 Base45 with `SPARSH1:` prefix (`<=` QR version 33, ECC M/L).

### `FR-08`: Lifecycle-Managed Offline Care Co-Pilot
* **2-Phase Memory Rule (`ExamLifecycleManager`):** Phase A (IMU + LRA) is completely unregistered/released before Phase B (`Gemma 3n E2B` via `LiteRT-LM`) can initialize; Phase A re-entry is blocked until `releaseLlm()` completes.
* **Graceful Fallback & Thermal Guard:** Always ships deterministic bilingual EN/HI templates (works with 0 VLM weights or RAM $< 6\text{ GB}$). If `gemma-3n-E2B-it-int4.litertlm` is sideloaded, queries `PowerManager.getThermalHeadroom(10)` (`>= 0.85` drops tokens `1024 -> 512` or falls back to CPU/template).
* **Output Safety (`CarePlanValidator` `V1`–`V6`):** Rejects any output containing drug/dose patterns, ungrounded numbers not in `ScreeningReport`, diagnosis claims, tier contradictions, missing doctor referral, or script violations—falling back immediately to deterministic templates.

### `FR-09`: Judge Telemetry HUD, 60s Self-Check & Replay HAL
* Live HUD displays `fs`, `f*`, `a_rms`, `TrafficStats` TX/RX (`0 B`), RAM PSS, and thermal headroom.
* 60s Self-Check evaluates 7 hardware/privacy/safety rows and exports `selfcheck.json`.
* `AssetFixtureReplay` swaps live IMU/haptics with recorded CSVs for deterministic offline demos and soak tests.

---

## 5. Non-Functional Requirements (`NFR-01`–`NFR-08`) & Edge-Case Matrix

| ID | Requirement | Target / Verification |
| :--- | :--- | :--- |
| `NFR-01` | Zero network egress | `INTERNET` absent from manifest; `TrafficStats` `0 B` TX/RX |
| `NFR-02` | Pure-Kotlin DSP | `:core-dsp` has 0 `android.*` / `androidx.*` / `kotlinx.coroutines.*` imports |
| `NFR-03` | Zero-GC sensor loop | `0` bytes allocated inside `onSensorChanged`, `ContactGuard`, `QuestPlusEngine`, `RombergEngine` |
| `NFR-04` | Real-time latency | `QuestPlusEngine.nextCmdAmp + update < 0.5 ms` |
| `NFR-05` | Memory discipline | Phase A `< 250 MB` PSS; Phase B (with VLM) `< 2.4 GB`; returns `< 250 MB` after unload |
| `NFR-06` | APK size | Signed release APK `< 25 MB` |
| `NFR-07` | Accessibility | $\ge 56\text{ dp}$ targets, Volume-key answers, EN/HI strings, offline TTS |
| `NFR-08` | Endurance | `10 / 10` consecutive cold-start Replay exam → Room → PDF loops without crash/ANR |

| Edge Case / Hazard | Deterministic Runtime Safeguard |
| :--- | :--- |
| **Over-damped pressing ($r < 0.45$)** | Coral auto-pause banner, trial discarded, same stimulus re-queued on `Ready`. |
| **Free air / no contact ($r > 0.94$)** | Trial discarded; after 2 consecutive trials prompts *"Touch corner gently to skin"*. |
| **LRA ceiling (`cmdAmp=255` missed $\ge 3\times$)** | Flags `OVER_CEILING_ELEVATED_RISK` (or `INCOMPLETE` if `deviceMaxVeqv < 15`)—never caps as normal. |
| **High sham guessing (`catchHonestyPct < 70`)** | Ring 3 turns coral, flags `LOW_CATCH_HONESTY`, advises re-test. |
| **Active symptoms + green vibration score** | DNS Symptom Override emits `SYMPTOM_OVERRIDE_REVIEW` regardless of `V-eqv`. |
| **Audible motor hum on numb foot** | Earphone-only pink-noise masking; loudspeaker strictly blocked; masking state logged on PDF. |
| **Romberg stumble / $>25^\circ$ tilt** | Immediate abort + safe retry prompt beside sturdy support. |
| **Unsupported ERM phone** | Disables SVPT at launch; keeps IDRS + Romberg Balance active. |

---

## 6. References
1. **Adenekan RAG, Adenekan AE, Leung KK, et al.** *"Smartphone-based App to Assess Diabetic Peripheral Neuropathy."* *J. Diabetes Sci. Technol.* (2026), DOI: `10.1177/19322968261426385`.
2. **Adenekan RAG, Reyes AG, Yoshida KT, et al.** *"A Comparative Analysis of Smartphone and Standard Tools for Touch Perception Assessment Across Multiple Body Sites."* *IEEE Trans. Haptics* 17(4), 970–977 (2024).
3. **Watson AB.** *"QUEST+: A general multidimensional Bayesian adaptive psychometric method."* *J. Vision* 17(3):10 (2017).
4. **Levitt H.** *"Transformed up-down methods in psychoacoustics."* *J. Acoust. Soc. Am.* 49(2B), 467–477 (1971).
5. **Bolanowski SJ, Gescheider GA, Verrillo RT, Checkosky CM.** *"Four channels mediate the mechanical aspects of touch."* *J. Acoust. Soc. Am.* 84(5), 1680–1694 (1988).
6. **Morioka M, Griffin MJ.** *"Thresholds for the perception of hand-transmitted vibration."* *Somatosensory & Motor Research* 22(4), 281–297 (2005).
7. **ISO 13091-1 / ISO 13091-2.** *Mechanical vibration — Vibrotactile perception thresholds for the assessment of nerve dysfunction.*
8. **Young MJ, Breddy JL, Veves A, Boulton AJM.** *"The prediction of diabetic neuropathic foot ulceration using vibration perception thresholds."* *Diabetes Care* 17(6), 557–560 (1994).
9. **Mancini M, Salarian A, Carlson-Kuhta P, et al.** *"ISway: a sensitive, valid and reliable measure of postural control."* *J. Neuroengineering Rehabil.* 9:59 (2012).
10. **Mohan V, Deepa R, Deepa M, et al.** *"A simplified Indian Diabetes Risk Score for screening for undiagnosed diabetic subjects."* *J. Assoc. Physicians India* 53, 759–763 (2005).
11. **Anjana RM, Unnikrishnan R, Deepa M, et al. (ICMR-INDIAB).** *The Lancet Diabetes & Endocrinology* (2023).
12. **International Working Group on the Diabetic Foot (IWGDF).** *Guidelines on the prevention and management of diabetes-related foot disease.*
