# Plantar Vision & Original Master PRD Staging (`feat/plantar-vision-original-prd`)

This branch preserves the original 12-chapter Sparsh 2.0 Master PRD and brings over the plantar vision pipeline from `ashum9/sparshAI@ea65adb` without altering the camera-free Core build on `main`.

## Source Provenance

- **Original PRD:** [`SPARSH_FINAL_PRD.md`](SPARSH_FINAL_PRD.md) (verbatim, 342,789 bytes, SHA-256 `6ef8922e6edc44268d5676ffa6269822f42a26edbb46e6f84d43d6fd2cd7eb8f`).
- **Source repo / commit:** `ashum9/sparshAI` @ `ea65adb`.

## What Is Active vs. Staged

| Path | Status on this branch | Notes |
| :--- | :--- | :--- |
| `docs/SPARSH_FINAL_PRD.md` | Reference doc | Full 12-chapter Master PRD baseline. |
| `android-app/core-dsp/src/main/kotlin/com/sparsh/dsp/PerfusionPairAnalyzer.kt` | **Compiled & tested** | Pure-Kotlin Flash-On minus Flash-Off relative perfusion analyzer (reuses existing `PrimitiveSort` in `ImuRing.kt`). |
| `android-app/core-dsp/src/main/kotlin/com/sparsh/dsp/YoloPostProcessor.kt` | **Compiled & tested** | Pure-Kotlin YOLOv11n-seg decoder, NMS, 160x160 sigmoid mask union, 5-zone mapping, and ₹10 coin (27 mm) area scaling. |
| `android-app/core-dsp/src/test/kotlin/com/sparsh/dsp/PlantarVisionDspTest.kt` | **Compiled & tested** | Worked-example checks (`RP-HIL-06` and `ML-YOLO-05`). |
| `android-app/core-vision-gpu/` | **Staged (not in `settings.gradle.kts`)** | `PerfusionRenderer.kt`, `PlantarCameraController.kt`, `YoloWoundSegmenter.kt`, `res/raw/perfusion_frag.glsl`, `build.gradle.kts`. Kept out of the Gradle build so Core stays camera-free and does not pull LiteRT vision/GPU deps yet. |
| `android-app/plantar-ui/PlantarVisionScreen.kt` | **Staged (not in `:app/src/main`)** | Compose UI (`SCR-07`) for live GLES preview, palm blanching demo, baseline lock, opacity slider, and capture/analysis. |
| `ml-training/` | **Staged offline scripts** | `train_yolo_dfu_seg.py`, `dfu_data.yaml`, `requirements.txt`, and `tests/test_yolo_dfu_pipeline.py` (artifact gate skips until trained on FUSeg+AZH). |

## Wiring Checklist (When Enabling Live Plantar Vision)

To promote the staged code into an active Gradle module and APK screen:

1. **Gradle & LiteRT deps (`android-app/settings.gradle.kts`, `android-app/gradle/libs.versions.toml`):**
   - Add `include(":core-vision-gpu")` to `settings.gradle.kts`.
   - Add `litert` and `litert-gpu` library entries in `libs.versions.toml` (referenced as `libs.litert` and `libs.litert.gpu` in `core-vision-gpu/build.gradle.kts`, originally `2.5.0`).
   - Add `implementation(project(":core-vision-gpu"))` to `android-app/app/build.gradle.kts`.
2. **Core DSP model & telemetry fields (`:core-dsp`, `:core-sensors`):**
   - Add `com.sparsh.dsp.model.MlDelegate` (`QNN_HTP`, `GPU`, `CPU_XNNPACK`, `NONE`) and `com.sparsh.dsp.model.PlantarVisionResult`.
   - Add `visionFps`, `shaderMs`, `yoloDelegate`, and `yoloInferenceMs` fields to `TelemetrySnapshot` (alongside `lastEventCode`).
3. **App container, lifecycle, and settings (`:app`):**
   - Expose `container.settings.forceCpuVision`.
   - Expose `container.lifecycle.register(PhaseAResource)`, `unregister(...)`, and `closeCameraAndVision()`.
   - Confirm `container.session.activeProfile` and `container.session.sessionId` match the expected types.
4. **Screen & manifest (`:app`):**
   - Move `android-app/plantar-ui/PlantarVisionScreen.kt` into `android-app/app/src/main/kotlin/com/sparsh/app/ui/exam/`.
   - Wire `SparshTopBar`, `PermissionDeniedCard`, and `LocalSparshColors` tokens used by `PlantarVisionScreen.kt`.
   - Add `android.permission.CAMERA` to `AndroidManifest.xml` (Core `main` intentionally omits `CAMERA`).
   - Add the missing `R.string.*` entries: `plantar_align`, `plantar_cam_unavail_fmt`, `barrier_text`, `barrier_sub`, `plantar_perm_title`, `plantar_perm_body`, `frame_sharp`, `frame_blur`, `shader_fallback_note`, `perfusion_label`, `mode_foot_scan`, `mode_palm_demo`, `overlay_label`, `baseline_locked`, `btn_lock_baseline`, `coin_ring_label`, `btn_skip`, and `btn_capture_analyze`.
   - Wire the `SCR-07` route in `SparshNavHost.kt` and feed `PlantarVisionResult` into `ClinicalFusion` / Vault persistence.
5. **Model artifact:**
   - Train/export with `ml-training/train_yolo_dfu_seg.py` and place `models/yolo11n_dfu_int8.tflite` into `app/src/main/assets/`.
