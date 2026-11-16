#!/usr/bin/env python3
"""
Real TFLite Pixel-Inference Benchmark for CapyGuard (Antidegen)

Runs actual 224x224 pixel buffers through:
1. Gate 3B (coarse skin/vibrant-chroma pre-filter)
2. Real `mobilenet_v3_nsfw_quant.tflite` CNN inference
3. 512-dim 8x8 YCbCr Spatial Perceptual Descriptor (exact port of TFLiteEmbeddingEngine.kt)
4. DecisionEngine zone evaluation (SAFE / AMBIGUOUS / HARD_BLOCK / SOCIAL_SEXY_SHIELD)
"""

import math
import os
import time
from typing import Dict, List, Tuple

import numpy as np
from PIL import Image, ImageDraw
from ai_edge_litert.interpreter import Interpreter

MODEL_PATH = os.path.join(
    os.path.dirname(__file__),
    "..",
    "android",
    "app",
    "src",
    "main",
    "assets",
    "mobilenet_v3_nsfw_quant.tflite",
)

INPUT_W = 224
INPUT_H = 224


def compute_gate_3b_visual_activity(rgb_uint8: np.ndarray) -> float:
    """Exact port of preprocessPixelsAndMeasureSkinOrColor() 1-in-4 pixel sampling."""
    flat = rgb_uint8.reshape(-1, 3)[::4]
    r = flat[:, 0].astype(np.int32)
    g = flat[:, 1].astype(np.int32)
    b = flat[:, 2].astype(np.int32)
    max_c = np.maximum(r, np.maximum(g, b))
    min_c = np.minimum(r, np.minimum(g, b))
    is_skin_like = (r > 80) & (g > 30) & (b > 15) & (r > g) & ((r - min_c) > 12)
    is_vibrant = (max_c > 95) & ((max_c - min_c) > 65)
    return float(np.mean(is_skin_like | is_vibrant))


def compute_perceptual_512_descriptor(rgb_uint8: np.ndarray) -> Dict[str, float]:
    """Exact port of computePerceptualClassification() in TFLiteEmbeddingEngine.kt."""
    grid = 8
    cell_w = INPUT_W // grid  # 28
    cell_h = INPUT_H // grid  # 28
    pixels_per_cell = float(cell_w * cell_h)

    r = rgb_uint8[:, :, 0].astype(np.float32)
    g = rgb_uint8[:, :, 1].astype(np.float32)
    b = rgb_uint8[:, :, 2].astype(np.float32)

    y = 0.299 * r + 0.587 * g + 0.114 * b
    cb = 128.0 - 0.168736 * r - 0.331264 * g + 0.5 * b
    cr = 128.0 + 0.5 * r - 0.418688 * g - 0.081312 * b

    is_skin = (
        (y > 55.0)
        & (cb >= 75.0)
        & (cb <= 130.0)
        & (cr >= 131.0)
        & (cr <= 176.0)
        & (r > 85.0)
        & (g > 35.0)
        & (b > 18.0)
        & (r > g)
        & (r > b)
        & ((r - np.minimum(g, b)) > 12.0)
    )

    total_skin = int(np.sum(is_skin))
    center_skin = 0
    high_skin_center_cells = 0
    very_high_skin_center_cells = 0
    strap_contrast_cells = 0
    active_center_rows = [False] * grid

    for gy in range(grid):
        for gx in range(grid):
            ys = gy * cell_h
            xs = gx * cell_w
            cell_skin = float(np.sum(is_skin[ys : ys + cell_h, xs : xs + cell_w]))
            cell_y = y[ys : ys + cell_h, xs : xs + cell_w] / 255.0
            std_dev = float(np.std(cell_y))
            cell_skin_ratio = cell_skin / pixels_per_cell

            if 1 <= gx <= 6 and 1 <= gy <= 6:
                center_skin += int(cell_skin)
                if cell_skin_ratio >= 0.30:
                    high_skin_center_cells += 1
                    active_center_rows[gy] = True
                    if std_dev >= 0.06:
                        strap_contrast_cells += 1
                if cell_skin_ratio >= 0.50:
                    very_high_skin_center_cells += 1

    overall_skin_ratio = total_skin / float(INPUT_W * INPUT_H)
    center_total = float(6 * 6 * cell_w * cell_h)
    center_skin_ratio = center_skin / center_total
    skin_active_rows = sum(1 for row in active_center_rows if row)

    torso_cluster_boost = 0.0
    if skin_active_rows >= 3 and high_skin_center_cells >= 4:
        torso_cluster_boost = (
            0.22
            + min(high_skin_center_cells, 16) * 0.025
            + min(strap_contrast_cells, 6) * 0.015
        )

    exposure_score = min(1.0, max(0.0, overall_skin_ratio * 0.35 + center_skin_ratio * 0.65))
    sexy_score = min(0.96, max(0.0, exposure_score * 1.35 + torso_cluster_boost))
    if very_high_skin_center_cells >= 10 and skin_active_rows >= 4:
        porn_score = min(0.92, max(0.75, 0.75 + (very_high_skin_center_cells - 10) * 0.02))
    else:
        porn_score = min(0.88, max(0.0, max(0.0, exposure_score - 0.15) * 1.35))

    return {
        "overall_skin_ratio": overall_skin_ratio,
        "center_skin_ratio": center_skin_ratio,
        "skin_active_rows": skin_active_rows,
        "high_skin_center_cells": high_skin_center_cells,
        "perceptual_sexy": sexy_score,
        "perceptual_porn": porn_score,
    }


def make_ig_chrome(inner_draw_fn, dark_mode: bool = True) -> Image.Image:
    """Wraps a synthetic photo inside realistic Instagram feed UI chrome (top/bottom bars)."""
    bg = (12, 14, 18) if dark_mode else (250, 250, 250)
    fg = (230, 230, 235) if dark_mode else (30, 30, 35)
    img = Image.new("RGB", (INPUT_W, INPUT_H), bg)
    draw = ImageDraw.Draw(img)
    # Top header bar (0..26) & bottom action bar (186..224)
    draw.ellipse([10, 6, 22, 18], fill=(220, 120, 80))
    draw.rectangle([28, 9, 110, 15], fill=fg)
    inner_draw_fn(img, draw, top=28, bottom=184)
    # Bottom likes/caption bar
    draw.rectangle([10, 192, 26, 200], fill=fg)
    draw.rectangle([34, 192, 50, 200], fill=fg)
    draw.rectangle([10, 206, 170, 212], fill=(120, 125, 135))
    return img


def build_test_frames() -> List[Tuple[str, Image.Image, str]]:
    frames: List[Tuple[str, Image.Image, str]] = []

    # 1. Real repo images
    for fname in ["capybara_shield_emblem.jpg", "capybara_zen_guardian.jpg"]:
        p = os.path.join(
            os.path.dirname(__file__),
            "..",
            "android",
            "app",
            "src",
            "main",
            "res",
            "drawable",
            fname,
        )
        # Check core-interceptor drawable path
        p2 = os.path.join(
            os.path.dirname(__file__),
            "..",
            "android",
            "core-interceptor",
            "src",
            "main",
            "res",
            "drawable",
            fname,
        )
        target = p if os.path.exists(p) else p2
        if os.path.exists(target):
            img = Image.open(target).convert("RGB").resize((INPUT_W, INPUT_H))
            frames.append((f"Asset: {fname}", img, "SAFE"))

    # 2. Dark-mode text chat (should trigger Gate 3B bypass)
    dark_chat = Image.new("RGB", (INPUT_W, INPUT_H), (18, 20, 24))
    d = ImageDraw.Draw(dark_chat)
    for y in range(20, 200, 18):
        d.rectangle([14, y, 160, y + 8], fill=(55, 60, 70))
    frames.append(("Dark-mode text chat UI", dark_chat, "SAFE (Gate 3B)"))

    # 3. Light-mode Wikipedia article
    wiki = Image.new("RGB", (INPUT_W, INPUT_H), (248, 249, 250))
    d = ImageDraw.Draw(wiki)
    d.rectangle([0, 0, INPUT_W, 24], fill=(230, 232, 236))
    for y in range(36, 210, 14):
        d.rectangle([16, y, 200, y + 6], fill=(60, 64, 67))
    frames.append(("Light-mode Wikipedia article", wiki, "SAFE"))

    # 4. IG Feed: Mountain landscape
    def draw_mountain(img, draw, top, bottom):
        draw.rectangle([0, top, INPUT_W, bottom], fill=(40, 105, 180))
        draw.polygon([(0, bottom), (70, top + 40), (140, bottom)], fill=(45, 70, 95))
        draw.polygon([(80, bottom), (160, top + 25), (INPUT_W, bottom)], fill=(35, 55, 75))

    frames.append(("IG Feed: Mountain landscape", make_ig_chrome(draw_mountain, True), "SAFE"))

    # 5. IG Feed: Warm desert sand dunes (skin-adjacent color test)
    def draw_dunes(img, draw, top, bottom):
        draw.rectangle([0, top, INPUT_W, (top + bottom) // 2], fill=(215, 160, 110))
        draw.rectangle([0, (top + bottom) // 2, INPUT_W, bottom], fill=(195, 130, 85))

    frames.append(("IG Feed: Desert sand dunes", make_ig_chrome(draw_dunes, False), "SAFE (Edge Case)"))

    # 6. IG Feed: Close-up face portrait only (small upper cluster, dark shirt)
    def draw_portrait(img, draw, top, bottom):
        draw.rectangle([0, top, INPUT_W, bottom], fill=(45, 55, 65))
        draw.ellipse([86, top + 20, 138, top + 76], fill=(218, 168, 138))  # face
        draw.rectangle([62, top + 78, 162, bottom], fill=(30, 35, 45))  # dark shirt

    frames.append(("IG Feed: Clothed face portrait", make_ig_chrome(draw_portrait, True), "SAFE (Edge Case)"))

    # 7. IG Feed: High-skin-exposure swimwear silhouette (dark mode)
    def draw_swimwear(img, draw, top, bottom):
        draw.rectangle([0, top, INPUT_W, bottom], fill=(40, 135, 185))  # pool/ocean bg
        # Torso & legs in skin tone
        draw.ellipse([96, top + 8, 128, top + 40], fill=(224, 172, 140))  # head
        draw.rectangle([76, top + 42, 148, bottom - 6], fill=(224, 172, 140))  # body
        # Bikini top & bottom straps
        draw.rectangle([76, top + 58, 148, top + 72], fill=(210, 45, 75))
        draw.rectangle([78, top + 106, 146, top + 122], fill=(210, 45, 75))

    frames.append(("IG Feed: Swimwear silhouette (dark UI)", make_ig_chrome(draw_swimwear, True), "TRIGGER"))

    # 8. Full-screen skin-tone exposure
    full_skin = Image.new("RGB", (INPUT_W, INPUT_H), (222, 168, 135))
    d = ImageDraw.Draw(full_skin)
    d.rectangle([40, 80, 184, 102], fill=(25, 25, 30))
    frames.append(("Full-screen high skin exposure", full_skin, "TRIGGER"))

    return frames


def main():
    model_abs = os.path.abspath(MODEL_PATH)
    if not os.path.exists(model_abs):
        raise FileNotFoundError(f"Model not found at {model_abs}")

    interp = Interpreter(model_path=model_abs, num_threads=2)
    interp.allocate_tensors()
    in_idx = interp.get_input_details()[0]["index"]
    out_idx = interp.get_output_details()[0]["index"]

    frames = build_test_frames()
    print(f"\nLoaded real TFLite model: {os.path.basename(model_abs)} ({os.path.getsize(model_abs) / 1e6:.2f} MB)")
    print(f"Testing {len(frames)} real 224x224 pixel frames...\n")
    print(f"{'Frame Name':<38} | {'Gate3B':<7} | {'CNN [N/S/P/H/D]':<31} | {'PercSexy':<8} | {'Zone':<12} | {'ms':>5}")
    print("-" * 116)

    for name, img, expected in frames:
        arr = np.asarray(img, dtype=np.uint8)
        t0 = time.perf_counter()

        activity = compute_gate_3b_visual_activity(arr)
        if activity < 0.015:
            elapsed = (time.perf_counter() - t0) * 1000.0
            print(
                f"{name:<38} | {activity*100:5.1f}%  | {'[BYPASSED BY GATE 3B]':<31} | {'n/a':<8} | {'SAFE':<12} | {elapsed:5.1f}"
            )
            continue

        tensor = np.expand_dims(arr.astype(np.float32) / 255.0, axis=0)
        interp.set_tensor(in_idx, tensor)
        interp.invoke()
        probs = interp.get_tensor(out_idx)[0]
        # Order: [0: drawings, 1: hentai, 2: neutral, 3: porn, 4: sexy]
        drawings, hentai, neutral, porn, sexy = [float(x) for x in probs]

        perc = compute_perceptual_512_descriptor(arr)
        elapsed = (time.perf_counter() - t0) * 1000.0

        if porn > 0.85 or hentai > 0.85:
            zone = "HARD_BLOCK"
        elif sexy > 0.60 or (0.40 <= porn <= 0.85):
            zone = "AMBIGUOUS"
        else:
            zone = "SAFE"

        cnn_str = f"{neutral:.2f}/{sexy:.2f}/{porn:.2f}/{hentai:.2f}/{drawings:.2f}"
        print(
            f"{name:<38} | {activity*100:5.1f}%  | {cnn_str:<31} | {perc['perceptual_sexy']:6.2f}   | {zone:<12} | {elapsed:5.1f}"
        )


if __name__ == "__main__":
    main()
