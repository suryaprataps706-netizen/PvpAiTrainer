#!/usr/bin/env python3
"""
PvpAiTrainer — Gameplay Footage & Telemetry Analyzer (Method B)
===============================================================
Creates an approximate PlayerStyleProfile JSON file ready to drop into:
    plugins/PvpAiTrainer/imports/<output>.json
and import in-game via:
    /pvpbot style import <output>.json "<Profile Name>"

Supports two inputs:
  1. --telemetry <file.csv> : Analyzes tick-by-tick Minecraft gameplay telemetry
     (highest accuracy across all 11 Player Style dimensions).
  2. --video <clip.mp4>     : Analyzes publicly available Minecraft PvP gameplay
     footage using OpenCV dense/sparse optical flow + hotbar region change detection
     to approximate aim smoothness, flickiness, strafe cadence, and weapon-switching
     frequency. (Requires `pip install opencv-python numpy`.)

HONESTY NOTE:
  This tool only analyzes the recording/telemetry file you explicitly supply.
  It never retrieves private player data and clearly marks video-only parameters
  that cannot be read reliably from pixels (such as exact totem swap delay) with
  neutral editable defaults so you can refine them in the in-game Style Editor.
"""

import argparse
import csv
import json
import math
import os
import sys


def clamp(v, lo, hi):
    return round(max(lo, min(hi, float(v))), 2)


def wrap_deg(d):
    d = d % 360.0
    if d >= 180.0:
        d -= 360.0
    if d < -180.0:
        d += 360.0
    return d


def analyze_csv_telemetry(csv_path, name):
    rows = []
    with open(csv_path, "r", encoding="utf-8") as f:
        reader = csv.DictReader(f)
        for row in reader:
            rows.append({k.strip(): float(v) for k, v in row.items() if v is not None and v.strip() != ""})

    if len(rows) < 10:
        raise ValueError("CSV telemetry requires at least 10 ticks.")

    aim_speeds, aim_jerks = [], []
    last_yaw_delta = 0.0
    strafe_switches = 0
    last_strafe_sign = 0
    lat_sum, move_samples = 0.0, 0
    backpedal_ticks = 0
    sprint_ticks = 0
    air_ticks = 0
    block_ticks = 0
    swings = 0
    slot_switches = 0
    crystals = 0
    anchors = 0
    gapples = 0
    totems = 0
    dists = []

    for i, r in enumerate(rows):
        yaw = r.get("yaw", 0.0)
        pitch = r.get("pitch", 0.0)
        x = r.get("x", 0.0)
        z = r.get("z", 0.0)
        slot = int(r.get("slot", 0))

        if i > 0:
            prev = rows[i - 1]
            yd = wrap_deg(yaw - prev.get("yaw", 0.0))
            pd = pitch - prev.get("pitch", 0.0)
            spd = math.hypot(yd, pd)
            jerk = abs(yd - last_yaw_delta)
            if spd > 0.25:
                aim_speeds.append(spd)
                aim_jerks.append(jerk)
            last_yaw_delta = yd

            dx = x - prev.get("x", 0.0)
            dz = z - prev.get("z", 0.0)
            yr = math.radians(yaw)
            lx, lz = -math.sin(yr), math.cos(yr)
            rx, rz = -lz, lx
            fwd = dx * lx + dz * lz
            lat = dx * rx + dz * rz
            if dx * dx + dz * dz > 0.001:
                lat_sum += lat
                move_samples += 1
                if fwd < -0.04:
                    backpedal_ticks += 1
                sign = 1 if lat > 0.04 else (-1 if lat < -0.04 else 0)
                if sign != 0 and last_strafe_sign != 0 and sign != last_strafe_sign:
                    strafe_switches += 1
                if sign != 0:
                    last_strafe_sign = sign

            if slot != int(prev.get("slot", slot)):
                slot_switches += 1

        swings += int(r.get("swing", 0))
        if r.get("blocking", 0) > 0.5:
            block_ticks += 1
        if r.get("sprinting", 0) > 0.5:
            sprint_ticks += 1
        if r.get("on_ground", 1) < 0.5:
            air_ticks += 1
        crystals += int(r.get("crystal", 0))
        anchors += int(r.get("anchor", 0))
        gapples += int(r.get("gapple", 0))
        totems += int(r.get("totem", 0))
        d = r.get("dist", 0.0)
        if 0.1 < d < 12.0:
            dists.append(d)

    n = len(rows)
    secs = max(1.0, n / 20.0)
    avg_spd = sum(aim_speeds) / max(1, len(aim_speeds))
    avg_jerk = sum(aim_jerks) / max(1, len(aim_jerks))
    jerk_ratio = avg_jerk / max(0.5, avg_spd)

    total_exp = crystals + anchors
    avg_dist = sum(dists) / len(dists) if dists else 2.95
    back_ratio = backpedal_ticks / n
    sprint_ratio = sprint_ticks / n
    block_ratio = block_ticks / n

    return {
        "display_name": name,
        "source_method": "TELEMETRY_IMPORT",
        "note": f"Approximate profile analyzed from {os.path.basename(csv_path)} ({n} ticks)",
        "spacing_bias": clamp((avg_dist - 2.95) * 0.35, -0.45, 0.45),
        "crit_jump_bias": clamp((air_ticks / n) * 2.2, 0.0, 1.0),
        "strafe_frequency": clamp(0.60 + (strafe_switches / secs) * 0.45, 0.50, 1.80),
        "strafe_direction_bias": clamp((lat_sum / max(1, move_samples)) * 6.0, -1.0, 1.0),
        "cps_multiplier": clamp(0.75 + (swings / secs) / 16.0, 0.75, 1.30),
        "aim_smoothness": clamp(1.05 - jerk_ratio * 0.55, 0.20, 1.00),
        "reaction_bias": 1.00,
        "crystal_preference": clamp(crystals / total_exp if total_exp > 0 else 0.60, 0.0, 1.0),
        "crystal_aggression": clamp(0.40 + (total_exp / (secs * 1.5)) if total_exp > 0 else 0.55, 0.20, 1.00),
        "totem_priority": clamp(0.65 + totems * 0.10, 0.20, 1.00),
        "s_tap_ratio": clamp(back_ratio * 3.0, 0.0, 1.0),
        "combo_commitment": clamp(0.30 + sprint_ratio * 0.65, 0.20, 1.00),
        "weapon_switch_eagerness": clamp(0.25 + (slot_switches / secs) * 0.35, 0.20, 1.00),
        "aggression_offset": clamp((sprint_ratio - block_ratio - 0.35) * 0.45, -0.30, 0.30),
        "defensive_tendency": clamp(0.20 + block_ratio * 2.4 + gapples * 0.12 + back_ratio * 0.6, 0.10, 1.00),
    }


def analyze_video_footage(video_path, name, sample_fps=15):
    try:
        import cv2
        import numpy as np
    except ImportError:
        raise RuntimeError(
            "Video analysis requires OpenCV and NumPy: pip install opencv-python numpy"
        )

    cap = cv2.VideoCapture(video_path)
    if not cap.isOpened():
        raise IOError(f"Could not open video file: {video_path}")

    fps = cap.get(cv2.CAP_PROP_FPS) or 30.0
    step = max(1, int(round(fps / sample_fps)))
    prev_gray = None
    prev_hotbar = None
    prev_dx = 0.0

    flow_mags, flow_jerks = [], []
    hotbar_changes = 0
    strafe_flips = 0
    last_hx_sign = 0
    frames_used = 0
    idx = 0

    while True:
        ret, frame = cap.read()
        if not ret:
            break
        if idx % step != 0:
            idx += 1
            continue
        idx += 1

        h, w = frame.shape[:2]
        small = cv2.resize(frame, (320, 180))
        gray = cv2.cvtColor(small, cv2.COLOR_BGR2GRAY)

        # Hotbar bottom-center region (approximate slot-highlight change heuristic)
        hotbar = gray[155:178, 85:235]
        if prev_gray is not None:
            flow = cv2.calcOpticalFlowFarneback(
                prev_gray[25:145, 40:280], gray[25:145, 40:280],
                None, 0.5, 2, 11, 2, 5, 1.1, 0
            )
            mean_dx = float(np.median(flow[..., 0]))
            mean_dy = float(np.median(flow[..., 1]))
            mag = math.hypot(mean_dx, mean_dy)
            jerk = abs(mean_dx - prev_dx)
            if mag > 0.35:
                flow_mags.append(mag)
                flow_jerks.append(jerk)
            prev_dx = mean_dx

            sign = 1 if mean_dx > 0.8 else (-1 if mean_dx < -0.8 else 0)
            if sign != 0 and last_hx_sign != 0 and sign != last_hx_sign:
                strafe_flips += 1
            if sign != 0:
                last_hx_sign = sign

            if prev_hotbar is not None:
                diff = float(np.mean(np.abs(hotbar.astype(np.float32) - prev_hotbar.astype(np.float32))))
                if diff > 14.0:
                    hotbar_changes += 1
            frames_used += 1

        prev_gray = gray
        prev_hotbar = hotbar

    cap.release()
    if frames_used < 15:
        raise ValueError("Video clip too short to extract reliable motion features.")

    secs = max(1.0, frames_used / float(sample_fps))
    avg_mag = sum(flow_mags) / max(1, len(flow_mags))
    avg_jerk = sum(flow_jerks) / max(1, len(flow_jerks))
    jerk_ratio = avg_jerk / max(0.5, avg_mag)

    return {
        "display_name": name,
        "source_method": "FOOTAGE_IMPORT",
        "note": (
            f"Approximate video motion profile from {os.path.basename(video_path)} "
            f"({frames_used} sampled frames). Fine-tune crystal/totem/defensive values in-game."
        ),
        "spacing_bias": 0.0,
        "crit_jump_bias": 0.50,
        "strafe_frequency": clamp(0.65 + (strafe_flips / secs) * 0.35, 0.50, 1.80),
        "strafe_direction_bias": 0.0,
        "cps_multiplier": clamp(0.88 + min(0.32, avg_mag * 0.04), 0.75, 1.30),
        "aim_smoothness": clamp(1.02 - jerk_ratio * 0.50, 0.20, 1.00),
        "reaction_bias": 1.00,
        "crystal_preference": 0.60,
        "crystal_aggression": 0.55,
        "totem_priority": 0.65,
        "s_tap_ratio": 0.35,
        "combo_commitment": 0.55,
        "weapon_switch_eagerness": clamp(0.25 + (hotbar_changes / secs) * 0.35, 0.20, 1.00),
        "aggression_offset": 0.0,
        "defensive_tendency": 0.45,
    }


def main():
    ap = argparse.ArgumentParser(description="Analyze public gameplay footage or telemetry into a PvpAiTrainer style JSON.")
    group = ap.add_mutually_exclusive_group(required=True)
    group.add_argument("--telemetry", help="Path to tick-by-tick CSV gameplay telemetry file")
    group.add_argument("--video", help="Path to recorded Minecraft PvP gameplay video (.mp4/.mkv)")
    ap.add_argument("--name", required=True, help="Display name for the profile, e.g. 'ItzRealMe Style'")
    ap.add_argument("--out", required=True, help="Output JSON file path (place in plugins/PvpAiTrainer/imports/)")
    args = ap.parse_args()

    if args.telemetry:
        profile = analyze_csv_telemetry(args.telemetry, args.name)
    else:
        profile = analyze_video_footage(args.video, args.name)

    with open(args.out, "w", encoding="utf-8") as f:
        json.dump(profile, f, indent=2)
    print(f"Saved approximate Player Style profile to {args.out}")
    print(json.dumps(profile, indent=2))


if __name__ == "__main__":
    main()
