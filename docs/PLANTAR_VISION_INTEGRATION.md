# Plantar Vision & Original Master PRD (`feat/plantar-vision-original-prd`)

This branch preserves the original 12-chapter Sparsh 2.0 Master PRD and wires the plantar vision pipeline from `ashum9/sparshAI@ea65adb` into the Android app build while keeping `main` camera-free.

## Source Provenance

- **Original PRD:** [`SPARSH_FINAL_PRD.md`](SPARSH_FINAL_PRD.md) (verbatim, 342,789 bytes, SHA-256 `6ef8922e6edc44268d5676ffa6269822f42a26edbb46e6f84d43d6fd2cd7eb8f`).
- **Source repo / commit:** `ashum9/sparshAI` @ `ea65adb`.

## Active Components on This Branch

| Path | Status | Notes |
| :--- | :--- | :--- |
| `docs/SPARSH_FINAL_PRD.md` | Reference doc | Full 12-chapter Master PRD baseline. |
| `android-app/core-dsp/src/main/kotlin/com/sparsh/dsp/PerfusionPairAnalyzer.kt` | **Compiled & tested** | Pure-Kotlin Flash-On minus Flash-Off relative perfusion analyzer (reuses `PrimitiveSort` in `ImuRing.kt`). |
| `android-app/core-dsp/src/main/kotlin/com/sparsh/dsp/YoloPostProcessor.kt` | **Compiled & tested** | Pure-Kotlin YOLOv11n-seg decoder, NMS, 160x160 sigmoid mask union, 5-zone mapping, and ₹10 coin (27 mm) area scaling. |
| `android-app/core-dsp/src/main/kotlin/com/sparsh/dsp/model/{Models,TelemetrySnapshot}.kt` | **Compiled & tested** | Added `MlDelegate`, `PlantarVisionResult`, and optional vision telemetry fields. |
| `android-app/core-dsp/src/test/kotlin/com/sparsh/dsp/PlantarVisionDspTest.kt` | **Compiled & tested** | Worked-example checks (`RP-HIL-06` and `ML-YOLO-05`). |
| `android-app/core-vision-gpu/` | **Wired & compiled** | Included in `settings.gradle.kts` and `:app` with LiteRT `2.5.0` (`litert`, `litert-gpu`) and R8 keep rules. |
| `android-app/app/src/main/kotlin/com/sparsh/app/ui/exam/PlantarVisionScreen.kt` | **Wired & compiled** | Reachable via `Routes.PLANTAR` from the **Plantar Vision & Perfusion** card on `HomeScreen` (with `CAMERA` permission and `PhaseAResource` barrier cleanup). |
| `ml-training/` | **Offline scripts** | `train_yolo_dfu_seg.py`, `dfu_data.yaml`, `requirements.txt`, and `tests/test_yolo_dfu_pipeline.py` (artifact gate skips until trained on FUSeg+AZH). |

## Remaining External / Optional Step

- **YOLOv11n-seg weights (`models/yolo11n_dfu_int8.tflite`):** Not bundled in this repo. Train/export with `ml-training/train_yolo_dfu_seg.py` and place the model in `app/src/main/assets/models/yolo11n_dfu_int8.tflite` (or keep it absent — `YoloWoundSegmenter` degrades gracefully to `MlDelegate.NONE` while live Camera2 + GLES 3.2 relative perfusion capture continues to work).
- **Clinical fusion / Room persistence:** Captured `PlantarVisionResult` is currently held in `ExamSessionState.plantarVision` and displayed on the `HomeScreen` card. Merging into `ClinicalFusion` and Room storage should follow a schema migration if promoting into `main`.
