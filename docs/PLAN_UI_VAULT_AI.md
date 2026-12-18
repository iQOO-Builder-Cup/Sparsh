# Sparsh — Member C Implementation Plan (`feat/ui-vault-ai`)
> **Role:** Repo Lead, Gradle/Privacy Gates, Local Vault, A4 PDF/QR, Offline AI Co-Pilot & Jetpack Compose UI Lead
> **Git Branch:** `feat/ui-vault-ai` (branched from `main`)
> **Reference Context:** Read this plan alongside `SPARSH_CORE_PRD.md`, `SPARSH_CORE_IMPLEMENTATION_PLAN.md`, and `SPARSH_TECHNICAL_BLUEPRINT.md`.

---

## 1. Scope, Owned Files & Hard Engineering Rules

### 1.1 Strictly Owned Directories
You **ONLY** create and edit files inside:
* Root & scripts: `scripts/**`, `android-app/build.gradle.kts`, `android-app/settings.gradle.kts`, `android-app/gradle/**`
* `android-app/core-vault-pdf/**`
* `android-app/core-ai-edge/**`
* `android-app/app/**` **EXCEPT** `TraceCollectorScreen.kt` and `HardwareSelfCheckRunner.kt` (owned by Member B) and `assets/fixtures/**` (owned by Member B)

### 1.2 Forbidden Directories (DO NOT TOUCH)
* **NEVER** create or edit DSP/math files in `core-dsp/` or hardware drivers in `core-sensors/`.

### 1.3 Non-Negotiable Safety, Privacy & Lifecycle Rules
1. **Zero `INTERNET` & Zero `CAMERA` Permissions:** `AndroidManifest.xml` must strip `INTERNET` and `ACCESS_NETWORK_STATE` via `tools:node="remove"`, and omit `CAMERA` completely.
2. **Immutable Clinical Vault (`SAF-08`):** `ReportDao` must have **zero `@Update` methods** on clinical numeric scores, tiers, or flags.
3. **Strict 2-Phase Memory Barrier (`ExamLifecycleManager`):** Phase A (IMU + LRA) must be completely closed before Phase B (`Gemma 3n E2B`) initializes, and Phase A re-entry is blocked until `releaseLlm()` finishes.
4. **Medical Safety Invariant (`CarePlanValidator` `V1`–`V6`):** LLM output must never introduce drugs/doses, ungrounded numbers, diagnosis claims, or tier contradictions; any failure immediately falls back to deterministic EN/HI templates.
5. **Accessibility & Copy:** $\ge 56\text{ dp}$ touch targets, EN + HI strings, Volume-key exam answers, and zero forbidden clinical claims (`./scripts/grep_forbidden_claims.sh .`).

---

## 2. Phase-Wise Implementation (`feat/ui-vault-ai`)

### Phase 0 — Repo Bootstrap & Automated Safety Gates (Unblocks Everyone)
**Goal:** Stand up the 5-module Gradle skeleton and safety/privacy scripts immediately so Member A and Member B can start Parallel Wave 1.

1. **5-Module Gradle Skeleton:**
   * Configure `settings.gradle.kts` (`:core-dsp`, `:core-sensors`, `:core-vault-pdf`, `:core-ai-edge`, `:app`), `gradle/libs.versions.toml` (Kotlin 2.5.0, AGP 9.x, Compose BOM, Room, ZXing `core`, `litertlm-android`, JUnit), and `minSdk = 29`, `targetSdk = 36`, `compileSdk = 36`, `arm64-v8a` only.
   * Add `verifyCoreDspPurity` Gradle task in `core-dsp/build.gradle.kts` failing on any `android.*`, `androidx.*`, or `kotlinx.coroutines.*` import.
   * Configure `AndroidManifest.xml` with `VIBRATE`, `HIGH_SAMPLING_RATE_SENSORS`, optional `RECORD_AUDIO`, and `tools:node="remove"` on `INTERNET` / `ACCESS_NETWORK_STATE`.
2. **Automation & Safety Scripts (`scripts/`):**
   * `grep_forbidden_claims.sh` + `forbidden_claims_allowlist.txt`
   * `verify_manifest_no_internet.sh` (`aapt2 dump permissions`)
   * `push_model.sh` (optional `adb push` + `.sha256` sidecar for `gemma-3n-E2B-it-int4.litertlm`)
   * `soak_10x.sh` (10-loop cold-start Replay soak)

> ### 🚀 MERGE ACTION — SYNC-0 (UNBLOCKING MEMBER A & MEMBER B)
> Verify `./gradlew :app:assembleDebug` and `verifyCoreDspPurity` pass, then **immediately** open a PR from `feat/ui-vault-ai` to `main` and merge **`SYNC-0`**. Notify Member A (`feat/core-dsp`) and Member B (`feat/sensors-replay`) to pull `main` and start Wave 1.

---

### Phase 1 (Parallel Wave 1 — Zero `:core-dsp` Dependency) — Design System, Standalone QR/TTS/VLM & 2-Phase Barrier
**Goal:** Build all `:core-dsp`-independent infrastructure in parallel while Member A writes `:core-dsp`.

1. **Design System & Bilingual Resources (`:app`):**
   * `Theme.kt` & `CommonUi.kt` (Material 3 tokens, 3-Ring gauge composable, $\ge 56\text{ dp}$ buttons, safety disclaimer banner).
   * `res/values/strings.xml` (English) and `res/values-hi/strings.xml` (Hindi Devanagari), plus `core-vault-pdf/src/main/res/font/noto_sans_devanagari_regular.ttf`.
2. **Standalone QR & Audio/AI Wrappers (`:core-vault-pdf`, `:core-ai-edge`):**
   * `QrEncoder.kt`: Compresses UTF-8 payload with `zlib` level 9, encodes in RFC 9285 Base45 with `SPARSH1:` prefix, generates ZXing QR bitmap (`<=` version 33, ECC M/L).
   * `OfflineTts.kt`: Android `TextToSpeech` wrapper supporting offline EN/HI playback.
   * `VoiceExamListener.kt`: Offline speech/keyword hook for `"Haan/Nahi"` and `"Yes/No"` during Floor-Rest Mode.
   * `Gemma3nCoPilot.kt`: Lazy `LiteRT-LM` singleton loading `gemma-3n-E2B-it-int4.litertlm` from app-private external storage, with `PowerManager.getThermalHeadroom(10)` guard (`>= 0.85` → reduce `maxNumTokens` `1024 -> 512` or switch GPU → CPU) and `AutoCloseable` release.
3. **2-Phase Memory Barrier (`:app`):**
   * `ExamLifecycleManager.kt`: Enforces strict teardown of Phase A before Phase B loads, blocks Phase A re-entry while Phase B is alive, and guarantees idempotent `releaseLlm()`.
   * Write & pass `ExamLifecycleManagerTest.kt` (`IT-LIFE-01..03`).

---

> ### ⛔ HARD STOP — SYNC-1 REQUIRED (DO NOT STUB `:core-dsp`)
> Phase 2 requires `PatientProfile`, `CalibrationProfile`, `SensoryExamResult`, `RombergResult`, `ScreeningReport`, `ClinicalFusion`, `IdrsCalculator`, `DnsSymptomChecker`, `CanonicalJson`, and `FhirBundleBuilder` from `:core-dsp`.
>
> **Check if `android-app/core-dsp/src/main/kotlin/com/sparsh/dsp/ClinicalFusion.kt` exists on your branch.**
> **If it is missing:**
> 1. **STOP IMMEDIATELY.** Do **NOT** create stub/mock domain classes or fake `ScreeningReport` models inside `:core-vault-pdf`, `:core-ai-edge`, or `:app`.
> 2. **Notify the user:** *"Phase 1 (`feat/ui-vault-ai`) is complete. Waiting on SYNC-1: please ask Member A (`feat/core-dsp`) to merge `:core-dsp` into `main`, then run `git fetch origin && git merge origin/main` before starting Phase 2."*

---

### Phase 2 (Parallel Wave 2 — After `SYNC-1`) — Room Vault, A4 PDF, Grounded Co-Pilot & Compose Screens
**Goal:** Complete local storage, A4 PDF/QR export, grounded AI validation, and all Compose UI screens (`SCR-01`–`SCR-08`).

1. **Local Vault & A4 PDF (`:core-vault-pdf`):**
   * `SparshDatabase.kt`, `VaultMappers.kt`, `ReportRepository.kt`: Room v1 storing `PatientProfile`, `CalibrationProfile` (24 h TTL), and `ScreeningReportEntity`. Enforce **zero `@Update` methods** on clinical numbers/tiers in `ReportDao`.
   * `SampleHistorySeeder.kt`: Toggleable 5-visit watermarked 6-month demo history.
   * `PdfReportGenerator.kt`: 1-page A4 vector `PdfDocument` with Noto Sans Devanagari, 3-ring summary, raw `g RMS` / `μm` / `dB` / $f^*$, EO/EC Romberg Ratio, acoustic masking state, DNS symptom flags, 6-month trend sparkline, and `QrEncoder` FHIR R4 QR + SHA-256.
   * Write & pass `QrEncoderAndFirewallTest.kt` (`SAF-08` reflection check for zero `@Update` + `UT-QR-04` QR version $\le 33$ round-trip).
2. **Grounded AI Co-Pilot & Validator (`:core-ai-edge`):**
   * `ClinicalPromptBuilder.kt`: Builds compact JSON prompt from `ScreeningReport` + Clinical Copy Guide rules.
   * `DeterministicCarePlan.kt`: Medically reviewed bilingual EN/HI templates (including `SYMPTOM_OVERRIDE_REVIEW`, `OVER_CEILING_ELEVATED_RISK`, `HIGH_IDRS_UNDIAGNOSED`, `LOW_CATCH_HONESTY`, `BALANCE_WITHOUT_SENSORY_LOSS`, `PROGRESSIVE_DRIFT`).
   * `CarePlanValidator.kt`: Enforces rules `V1` (no drugs/doses), `V2` (number grounding incl. Devanagari digits), `V3` (no diagnosis claims), `V4` (tier consistency + mandatory doctor referral), `V5` (forbidden claims), `V6` (script ratio & truncation fallback).
   * Write & pass `CarePlanValidatorTest.kt` (`SAF-04..07`).
3. **Jetpack Compose Screens (`SCR-01`–`SCR-08` in `:app`):**
   * `HomeScreen.kt` (`SCR-01`): Profile picker, Posture picker (Floor-Rest vs. 30s Demo), EN/HI toggle, ERM capability guard banner.
   * `IntakeScreen.kt` (`SCR-02`): 4 MDRF IDRS selectors (cm/in), 4 IWGDF foot-history checkboxes, 4 DNS symptom override toggles.
   * `CalibrationScreen.kt` (`SCR-03`), `SensoryExamScreen.kt` (`SCR-04`, Volume Up/Down + contact ratio meter), `RombergScreen.kt` (`SCR-05`, 15 s EO + 15 s EC + Quick-Demo + Skip), `ResultsScreen.kt` (`SCR-06`, 3 rings + 6-month drift + Co-Pilot + TTS), `PdfPreviewScreen.kt` (`SCR-07`), `TelemetryHudSheet.kt` (`SCR-08`).

---

> ### ⛔ HARD STOP — SYNC-2 REQUIRED (DO NOT STUB `:core-sensors`)
> Phase 3 requires `DeviceCapabilityProfiler`, `CalibrationRunner`, `SensoryExamRunner`, `RombergRunner`, `AcousticMaskingController`, `AssetFixtureReplay`, `HardwareSelfCheckRunner`, and `TraceCollectorScreen` from `:core-sensors` / Member B.
>
> **Check if `android-app/core-sensors/src/main/kotlin/com/sparsh/sensors/ExamRunners.kt` and `assets/fixtures/lra_sweep.csv` exist on your branch.**
> **If they are missing:**
> 1. **STOP IMMEDIATELY.** Do **NOT** write fake/stub `ExamRunners` or synthetic `AssetFixtureReplay` inside `:app`.
> 2. **Notify the user:** *"Phase 2 (`feat/ui-vault-ai`) is complete and all `:core-vault-pdf` / `:core-ai-edge` unit tests pass. Waiting on SYNC-2: please ask Member B (`feat/sensors-replay`) to merge `:core-sensors` + physical CSV fixtures into `main`, then run `git fetch origin && git merge origin/main` before starting Phase 3."*

---

### Phase 3 (After `SYNC-2`) — Final Wiring, Instrumented Suite, 10-Loop Soak & Release APK
**Goal:** Wire the complete app end-to-end, pass all Android instrumented and soak tests, and produce the signed release APK.

1. **Final App Wiring (`:app`):**
   * Wire `AppContainer.kt` and `SparshNavHost.kt` to real `:core-sensors` runners, `AssetFixtureReplay`, `HardwareSelfCheckRunner`, and `TraceCollectorScreen` (`SCR-09`).
   * Implement `SoakLoopRunner.kt` (debug-only hook for automated 10-loop cold-start Replay soak).
2. **Android Instrumented Verification (Emulator API 36 / Dev Phone):**
   * `ComposeUiAndAccessibilityTest.kt` (`UI-01..04`: $\ge 56\text{ dp}$ targets, EN/HI switching, disclaimer visible).
   * `LifecycleAndFallbackInstrumentedTest.kt` (`IT-LIFE-01..03`, `IT-FALLBACK-02..03`: 2-phase barrier + deterministic template fallback when VLM absent).
   * `OfflineNetworkInstrumentedTest.kt` (`IT-NET-02..04`: `TrafficStats` TX/RX $= 0\text{ B}$).
   * `VaultAndPdfInstrumentedTest.kt` (`IT-PDF-01..05`: single-page A4 `PdfRenderer`, Devanagari ink check, ZXing QR SHA-256 round-trip, Room reopen).
3. **10-Loop Soak, Release Build & Safety Gates:**
   ```bash
   cd android-app
   ./gradlew :core-dsp:check :core-dsp:slowTest :core-ai-edge:testDebugUnitTest :core-vault-pdf:testDebugUnitTest :app:testDebugUnitTest
   ./gradlew :app:connectedDebugAndroidTest :core-vault-pdf:connectedDebugAndroidTest
   ./gradlew :app:assembleRelease
   cd ..
   ./scripts/soak_10x.sh
   ./scripts/verify_manifest_no_internet.sh android-app/app/build/outputs/apk/release/app-release.apk
   ./scripts/grep_forbidden_claims.sh .
   ```
   Verify `app-release.apk < 25 MB` and `soak_10x.sh` reports `10/10 OK` with stable PSS (`< 250 MB`).

> ### 🚀 MERGE ACTION — SYNC-3 (FINAL RELEASE INTEGRATION)
> Once all unit tests, instrumented tests, `soak_10x.sh`, `verify_manifest_no_internet.sh`, and `grep_forbidden_claims.sh` pass:
> 1. Push `feat/ui-vault-ai` and open a Pull Request into `main`.
> 2. Merge **`SYNC-3`** into `main` and **notify Member B (`feat/sensors-replay`)** to pull `main` and run final physical-phone checkpoints + 6-row bench validation.
