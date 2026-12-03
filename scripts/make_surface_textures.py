#!/usr/bin/env python3
"""Regenerates the original Surface FX Laboratory textures (VFX Sample 1.16.4, engine 0.16.7), byte-identical.

Writes examples/vfx-sample/src/main/resources/assets/vfxsample/textures/decal/:
  sigil.png        256 x 256  a ritual sigil (rings, a heptagram, glyph ticks), white on transparent
  claw.png         256 x 256  three tapered claw gashes, white on transparent
  glyph_sheet.png  128 x 512  4-frame vertical sheet of a pulsing glyph (for Decal.Builder.frames)
Pure procedural art (NumPy + Pillow); no third-party image is used.
"""
import math
import pathlib
import numpy as np
from PIL import Image

OUT = pathlib.Path(__file__).resolve().parent.parent / "examples/vfx-sample/src/main/resources/assets/vfxsample/textures/decal"


def grid(n):
    y, x = np.mgrid[0:n, 0:n].astype(np.float64)
    u = (x + 0.5) / n * 2 - 1
    v = 1 - (y + 0.5) / n * 2
    return u, v


def line(u, v, ax, ay, bx, by, width):
    px, py = u - ax, v - ay
    dx, dy = bx - ax, by - ay
    t = np.clip((px * dx + py * dy) / (dx * dx + dy * dy), 0, 1)
    d = np.hypot(px - dx * t, py - dy * t)
    return np.clip(1 - (d - width) / 0.012, 0, 1)


def ring(r, radius, width):
    return np.clip(1 - (np.abs(r - radius) - width) / 0.012, 0, 1)


def save(alpha, name):
    a = (np.clip(alpha, 0, 1) * 255 + 0.5).astype(np.uint8)
    rgba = np.zeros(a.shape + (4,), np.uint8)
    rgba[..., 0] = rgba[..., 1] = rgba[..., 2] = 255
    rgba[..., 3] = a
    Image.fromarray(rgba, "RGBA").save(OUT / name, optimize=False, compress_level=9)


def sigil():
    n = 256
    u, v = grid(n)
    r = np.hypot(u, v)
    a = np.arctan2(v, u)
    m = np.maximum(ring(r, 0.94, 0.012), ring(r, 0.84, 0.006))
    m = np.maximum(m, ring(r, 0.36, 0.008))
    pts = [(0.8 * math.cos(math.pi / 2 + k * 2 * math.pi / 7), 0.8 * math.sin(math.pi / 2 + k * 2 * math.pi / 7)) for k in range(7)]
    for k in range(7):
        ax, ay = pts[k]
        bx, by = pts[(k + 3) % 7]
        m = np.maximum(m, line(u, v, ax, ay, bx, by, 0.007))
    ticks = (np.abs(((a / (2 * math.pi)) * 42) % 1 - 0.5) < 0.12) & (r > 0.86) & (r < 0.92)
    m = np.maximum(m, ticks.astype(np.float64))
    for k in range(7):
        cx, cy = 0.89 * math.cos(math.pi / 2 + (k + 0.5) * 2 * math.pi / 7), 0.89 * math.sin(math.pi / 2 + (k + 0.5) * 2 * math.pi / 7)
        m = np.maximum(m, np.clip(1 - (np.hypot(u - cx, v - cy) - 0.03) / 0.012, 0, 1))
    m *= np.clip((1 - r) / 0.02, 0, 1)
    save(m, "sigil.png")


def claw():
    n = 256
    u, v = grid(n)
    m = np.zeros_like(u)
    for k, off in enumerate((-0.42, 0.0, 0.42)):
        t = np.clip((v + 0.85) / 1.7, 0, 1)
        center = off + 0.18 * np.sin(t * math.pi * 0.9 + k) - 0.25 * (t - 0.5)
        width = 0.07 * np.sin(t * math.pi) ** 0.8 + 0.004
        inside = (v > -0.85) & (v < 0.85)
        m = np.maximum(m, np.where(inside, np.clip(1 - (np.abs(u - center) - width) / 0.02, 0, 1), 0))
    save(m, "claw.png")


def glyph_sheet():
    n, frames = 128, 4
    u, v = grid(n)
    r = np.hypot(u, v)
    sheet = []
    for f in range(frames):
        s = 0.55 + 0.35 * f / (frames - 1)
        m = ring(r, 0.9, 0.02) * (0.5 + 0.5 * f / (frames - 1))
        m = np.maximum(m, line(u, v, 0, -s, 0, s, 0.03))
        m = np.maximum(m, line(u, v, -s * 0.7, s * 0.2, s * 0.7, s * 0.2, 0.03))
        m = np.maximum(m, line(u, v, -s * 0.5, -s * 0.6, s * 0.5, -s * 0.6, 0.025))
        m *= np.clip((1 - r) / 0.03, 0, 1)
        sheet.append(m)
    save(np.concatenate(sheet, axis=0), "glyph_sheet.png")


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    sigil()
    claw()
    glyph_sheet()
    print("wrote", ", ".join(sorted(p.name for p in OUT.glob("*.png"))))
