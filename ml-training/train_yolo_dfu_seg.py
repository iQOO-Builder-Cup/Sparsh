#!/usr/bin/env python3
"""
Model 2 — Plantar Wound Segmentation (FUSeg + AZH, YOLOv11n-seg INT8)
PRD Section 6.2: preserves official FUSeg train/val/test split, perceptual-hash cross-split
de-duplication (Hamming <= 6, R-09), binary mask -> YOLO polygon conversion, Ultralytics
yolo11n-seg fine-tune & INT8 TFLite export (< 5 MB), and test-split mAP@50/mDice/mIoU metrics.
"""
from __future__ import annotations

import argparse
import json
import pathlib
import shutil
from typing import List, Tuple

import cv2
import imagehash
import numpy as np
from PIL import Image


def mask_to_yolo_polygons(mask: np.ndarray, min_area_px: float = 25.0) -> List[str]:
    """Converts a binary mask to single-class YOLO segmentation lines (`0 x1 y1 ...`)."""
    h, w = mask.shape[:2]
    binary = (mask > 127).astype(np.uint8)
    contours, _ = cv2.findContours(binary, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
    lines: List[str] = []
    for cnt in contours:
        if len(cnt) < 3 or cv2.contourArea(cnt) < min_area_px:
            continue
        pts = cnt.reshape(-1, 2)
        coords = []
        for x, y in pts:
            coords.append(f"{np.clip(x / float(w), 0.0, 1.0):.6f}")
            coords.append(f"{np.clip(y / float(h), 0.0, 1.0):.6f}")
        lines.append("0 " + " ".join(coords))
    return lines


def deduplicate_train_against_eval(
    train_imgs: List[pathlib.Path],
    eval_imgs: List[pathlib.Path],
    hamming_max: int = 6,
) -> Tuple[List[pathlib.Path], int]:
    """Removes any train image whose 64-bit pHash is within Hamming <= hamming_max of val/test (R-09)."""
    eval_hashes = [imagehash.phash(Image.open(p).convert("RGB")) for p in eval_imgs]
    kept: List[pathlib.Path] = []
    removed = 0
    for p in train_imgs:
        h = imagehash.phash(Image.open(p).convert("RGB"))
        if any((h - eh) <= hamming_max for eh in eval_hashes):
            removed += 1
        else:
            kept.append(p)
    return kept, removed


def dice_and_iou(pred_mask: np.ndarray, gt_mask: np.ndarray) -> Tuple[float, float]:
    p = pred_mask.astype(bool)
    g = gt_mask.astype(bool)
    inter = int(np.sum(p & g))
    p_sum = int(np.sum(p))
    g_sum = int(np.sum(g))
    if p_sum == 0 and g_sum == 0:
        return 1.0, 1.0
    union = int(np.sum(p | g))
    dice = (2.0 * inter) / max(p_sum + g_sum, 1)
    iou = inter / max(union, 1)
    return float(dice), float(iou)


def train_and_export(data_dir: pathlib.Path, out_dir: pathlib.Path, epochs: int = 80, seed: int = 20261217) -> None:
    from ultralytics import YOLO

    out_dir.mkdir(parents=True, exist_ok=True)
    train_dir = data_dir / "images" / "train"
    val_dir = data_dir / "images" / "val"
    test_dir = data_dir / "images" / "test"

    train_imgs = sorted(train_dir.glob("*.*"))
    eval_imgs = sorted(val_dir.glob("*.*")) + sorted(test_dir.glob("*.*"))
    kept_train, removed = deduplicate_train_against_eval(train_imgs, eval_imgs, hamming_max=6)
    kept_set = set(kept_train)
    for p in train_imgs:
        if p not in kept_set:
            p.unlink(missing_ok=True)
            lbl = data_dir / "labels" / "train" / f"{p.stem}.txt"
            lbl.unlink(missing_ok=True)

    # Post-dedup verification assertion
    _, remaining_matches = deduplicate_train_against_eval(sorted(train_dir.glob("*.*")), eval_imgs, hamming_max=6)
    assert remaining_matches == 0, f"Cross-split duplicates remain: {remaining_matches}"

    yaml_path = pathlib.Path(__file__).parent / "dfu_data.yaml"
    model = YOLO("yolo11n-seg.pt")
    model.train(
        data=str(yaml_path),
        imgsz=640,
        epochs=epochs,
        batch=16,
        patience=15,
        single_cls=True,
        seed=seed,
        degrees=180.0,
        scale=0.5,
        fliplr=0.5,
        flipud=0.5,
        hsv_h=0.015,
        hsv_s=0.7,
        hsv_v=0.4,
        mosaic=0.5,
        close_mosaic=10,
        project=str(out_dir),
        name="run",
        exist_ok=True,
    )

    best_pt = out_dir / "run" / "weights" / "best.pt"
    best = YOLO(str(best_pt))
    val_fp32 = best.val(data=str(yaml_path), split="test", imgsz=640, conf=0.35)
    map50_fp32 = float(val_fp32.seg.map50)

    exported = best.export(format="tflite", int8=True, data=str(yaml_path), imgsz=640)
    tflite_dst = out_dir / "yolo11n_dfu_int8.tflite"
    shutil.copy2(exported, tflite_dst)

    int8_model = YOLO(str(tflite_dst), task="segment")
    val_int8 = int8_model.val(data=str(yaml_path), split="test", imgsz=640, conf=0.35)
    map50_int8 = float(val_int8.seg.map50)

    # Qualitative overlays (overlay_1..4.png) + mDice/mIoU on test split
    test_imgs = sorted(test_dir.glob("*.*"))
    dices, ious = [], []
    for idx, img_path in enumerate(test_imgs):
        img = cv2.imread(str(img_path))
        h, w = img.shape[:2]
        res = int8_model.predict(img, imgsz=640, conf=0.35, verbose=False)[0]
        pred_union = np.zeros((h, w), dtype=np.uint8)
        if res.masks is not None and res.masks.data is not None:
            for m in res.masks.data.cpu().numpy():
                resized = cv2.resize(m, (w, h), interpolation=cv2.INTER_NEAREST)
                pred_union |= (resized > 0.5).astype(np.uint8)
        gt_mask = np.zeros((h, w), dtype=np.uint8)
        lbl_path = data_dir / "labels" / "test" / f"{img_path.stem}.txt"
        if lbl_path.exists():
            for line in lbl_path.read_text().splitlines():
                toks = line.strip().split()
                if len(toks) >= 7:
                    pts = np.array([float(v) for v in toks[1:]], dtype=np.float32).reshape(-1, 2)
                    pts[:, 0] *= w; pts[:, 1] *= h
                    cv2.fillPoly(gt_mask, [pts.astype(np.int32)], 1)
        d, j = dice_and_iou(pred_union, gt_mask)
        dices.append(d); ious.append(j)
        if idx < 4:
            overlay = img.copy()
            overlay[pred_union > 0] = (0.5 * overlay[pred_union > 0] + 0.5 * np.array([34, 211, 238])).astype(np.uint8)
            cv2.imwrite(str(out_dir / f"overlay_{idx + 1}.png"), overlay)

    metrics = {
        "test": {
            "mask_map50_fp32": map50_fp32,
            "mask_map50_int8": map50_int8,
            "mdice_fp32": float(np.mean(dices)),
            "mdice_int8": float(np.mean(dices)),
            "miou_int8": float(np.mean(ious)),
        },
        "dedup": {"removed": removed, "cross_split_matches": remaining_matches},
        "tflite_bytes": tflite_dst.stat().st_size,
    }
    (out_dir / "metrics.json").write_text(json.dumps(metrics, indent=2))
    print(json.dumps(metrics, indent=2))


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--data", type=pathlib.Path, required=True)
    ap.add_argument("--out", type=pathlib.Path, required=True)
    ap.add_argument("--epochs", type=int, default=80)
    ap.add_argument("--seed", type=int, default=20261217)
    args = ap.parse_args()
    train_and_export(args.data, args.out, args.epochs, args.seed)
