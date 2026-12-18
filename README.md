# Sparsh — The Pocket Biothesiometer & Postural Balance Screener

> **Screening Disclaimer:** Blood tests diagnose diabetes. Sparsh is an offline preventive screening and longitudinal trend tool for vibrotactile sensitivity and postural balance — **not** a clinical diagnosis. For unscreened adults, Sparsh combines India's validated MDRF IDRS risk score with objective screening metrics to prompt confirmatory HbA1c testing and physician foot exams.

---

## Architecture (100% Pure Kotlin · 0 Bytes Cloud · 0 ML Training)

* **Stack:** Pure Kotlin + Jetpack Compose (Material 3) + Room SQLite + ZXing + Android `PdfDocument` + optional sideloaded `LiteRT-LM` (`Gemma 3n E2B`).
* **Zero Cloud Egress & Zero Camera:** `android.permission.INTERNET` and `android.permission.ACCESS_NETWORK_STATE` are explicitly stripped via `tools:node="remove"` in `AndroidManifest.xml`, and `CAMERA` is omitted.
* **Five-Module Clean Graph (`android-app/`):**
  * `:core-dsp` — Pure Kotlin JVM module (`0` Android imports, `0` per-sample allocations): `ImuRing`, `Radix2Fft`, `Biquad`, `Calibrator` (`FR-01`), `ContactGuard` (`FR-02`), `QuestPlusEngine` + `ShamScheduler` + `SensoryExamSession` (`FR-03`), EO+EC `RombergEngine` (`FR-04`), `IdrsCalculator` + `DnsSymptomChecker` (`FR-05`), `ClinicalFusion` (`FR-06`), `CanonicalJson` + `FhirBundleBuilder` (`FR-07`).
  * `:core-sensors` — Android Hardware HAL: `DeviceCapabilityProfiler`, `HapticActuator` (API 36+ 110 Hz PWLE + resonant fallback), `ImuSource` (`HIGH_SAMPLING_RATE_SENSORS`), `AcousticMaskingController` (earphone-only pink noise), `ExamRunners`, and `AssetFixtureReplay`.
  * `:core-vault-pdf` — Room v1 vault (`SparshDatabase`, immutable `ReportDao`), `SampleHistorySeeder`, `QrEncoder` (zlib + RFC 9285 Base45 `SPARSH1:` QR), and `PdfReportGenerator` (1-page A4 vector PDF + Noto Sans Devanagari).
  * `:core-ai-edge` — `Gemma3nCoPilot`, `ClinicalPromptBuilder`, `CarePlanValidator` (`V1`–`V6`), `DeterministicCarePlan` (bilingual EN/HI fallback), `VoiceExamListener`, and `OfflineTts`.
  * `:app` — `ExamLifecycleManager` (strict 2-phase memory barrier), `TelemetryHudSheet`, `HardwareSelfCheckRunner`, `TraceCollectorScreen`, and Compose UI (`SCR-01`–`SCR-09`).

---

## 3-Branch Team Workflow & Sync Gates

| Branch | Owner | Scope | Sync Gate |
| :--- | :--- | :--- | :--- |
| `main` | Shared | Bootstrapped by Member C (`SYNC-0`), integrates all waves | `SYNC-0` → `SYNC-1` → `SYNC-2` → `SYNC-3` |
| `feat/core-dsp` | Member A | `:core-dsp` math, psychophysics, fusion, JVM & Monte Carlo tests | Merges **`SYNC-1`** into `main` |
| `feat/sensors-replay` | Member B | `:core-sensors`, `test-fixtures/*.csv`, `TraceCollectorScreen`, `HardwareSelfCheckRunner`, physical bench validation | Merges **`SYNC-2`** into `main` |
| `feat/ui-vault-ai` | Member C | Gradle/scripts, `:core-vault-pdf`, `:core-ai-edge`, `:app` UI & lifecycle | Merges **`SYNC-0`** & **`SYNC-3`** into `main` |

See [`docs/`](docs/) for the full specifications:
* [`docs/SPARSH_CORE_PRD.md`](docs/SPARSH_CORE_PRD.md)
* [`docs/SPARSH_CORE_IMPLEMENTATION_PLAN.md`](docs/SPARSH_CORE_IMPLEMENTATION_PLAN.md)
* [`docs/PLAN_CORE_DSP.md`](docs/PLAN_CORE_DSP.md)
* [`docs/PLAN_SENSORS_REPLAY.md`](docs/PLAN_SENSORS_REPLAY.md)
* [`docs/PLAN_UI_VAULT_AI.md`](docs/PLAN_UI_VAULT_AI.md)

---

## Build & Verification (JDK 21)

Open `android-app/` in Android Studio (or run with Gradle wrapper once synced):

```bash
cd android-app
./gradlew :core-dsp:check :core-dsp:slowTest
./gradlew :app:assembleDebug :app:assembleRelease
```

### Automated Safety & Privacy Gates

```bash
./scripts/grep_forbidden_claims.sh .
./scripts/verify_manifest_no_internet.sh android-app/app/build/outputs/apk/release/app-release-unsigned.apk
./scripts/soak_10x.sh
```

---

## Optional Offline VLM Sideload (`Gemma 3n E2B`)

The signed APK stays `< 25 MB` because the VLM weights are sideloaded to app-private external storage. Without the weights, the entire exam, 3-ring dashboard, bilingual deterministic care plan, and A4 Doctor PDF still work 100% offline.

```bash
./scripts/push_model.sh /path/to/gemma-3n-E2B-it-int4.litertlm
```

---

## Offline FHIR R4 QR Verification Recipe

Every exported A4 Doctor PDF embeds an offline FHIR R4 `Bundle` compressed with `zlib` (level 9) and encoded in RFC 9285 Base45 with prefix `SPARSH1:`:
1. Scan the QR code on the PDF to obtain `SPARSH1:...`.
2. Strip the `SPARSH1:` prefix and Base45-decode (`0-9A-Z $%*+-./:`) to compressed bytes.
3. `zlib.decompress(bytes)` to obtain the minified UTF-8 FHIR R4 JSON `Bundle`.
4. Reconstruct the canonical numeric JSON payload, compute lowercase hex `SHA-256`, and verify it equals `Bundle.identifier.value` and the checksum printed on the PDF.
