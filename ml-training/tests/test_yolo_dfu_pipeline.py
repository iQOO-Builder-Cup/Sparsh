"""
Standalone artifact verification for ML-YOLO-01 (PRD Section 10.11).
Skips cleanly until train_yolo_dfu_seg.py generates artifacts/yolo/metrics.json.
"""
from __future__ import annotations

import json
import pathlib

import pytest

ML_ROOT = pathlib.Path(__file__).resolve().parent.parent


def test_ml_yolo_01_artifact_metrics():
    mpath = ML_ROOT / "artifacts" / "yolo" / "metrics.json"
    if not mpath.exists():
        pytest.skip("Run train_yolo_dfu_seg.py on FUSeg+AZH to verify ML-YOLO-01 artifact gate")
    m = json.loads(mpath.read_text())
    assert m["dedup"]["cross_split_matches"] == 0
    assert m["test"]["mdice_int8"] >= 0.70
    assert m["test"]["mask_map50_fp32"] - m["test"]["mask_map50_int8"] <= 0.03
    assert m["tflite_bytes"] < 5 * 1024 * 1024
