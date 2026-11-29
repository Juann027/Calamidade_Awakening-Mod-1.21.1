#!/usr/bin/env python3
"""Generates the trail textures of Calamidade 0.16.0 (byte-identical on every run).

Engine:  src/main/resources/assets/calamidade_awakening/textures/trail/soft.png (default soft ribbon)
Sample:  examples/vfx-sample/src/main/resources/assets/vfxsample/textures/trails/*.png (Trail Laboratory)

All images are original, procedural and made here (no external assets). U runs along the trail (left = head),
V across it. Usage: python3 scripts/make_trail_textures.py
"""
import math
import os
import numpy as np
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ENGINE = os.path.join(ROOT, 'src/main/resources/assets/calamidade_awakening/textures/trail')
SAMPLE = os.path.join(ROOT, 'examples/vfx-sample/src/main/resources/assets/vfxsample/textures/trails')


def save(rgba, folder, name):
    os.makedirs(folder, exist_ok=True)
    img = Image.fromarray(np.clip(rgba * 255 + .5, 0, 255).astype(np.uint8), 'RGBA')
    img.save(os.path.join(folder, name), optimize=False, compress_level=9)


def grid(w, h):
    u = (np.arange(w) + .5) / w
    v = (np.arange(h) + .5) / h
    return np.meshgrid(u, v)


def value_noise(w, h, cells_u, cells_v, seed, wrap_u=True):
    """Smooth value noise tiling along U (so REPEAT mapping has no seam)."""
    rng = np.random.default_rng(seed)
    lattice = rng.random((cells_v + 1, cells_u + (0 if wrap_u else 1)))
    U, V = grid(w, h)
    x = U * cells_u
    y = V * cells_v
    x0 = np.floor(x).astype(int)
    y0 = np.floor(y).astype(int)
    fx = x - x0
    fy = y - y0
    fx = fx * fx * (3 - 2 * fx)
    fy = fy * fy * (3 - 2 * fy)
    cu = lattice.shape[1]
    a = lattice[y0, x0 % cu]
    b = lattice[y0, (x0 + 1) % cu]
    c = lattice[np.minimum(y0 + 1, cells_v), x0 % cu]
    d = lattice[np.minimum(y0 + 1, cells_v), (x0 + 1) % cu]
    return (a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy


def soft():
    w, h = 32, 16
    U, V = grid(w, h)
    across = np.abs(V * 2 - 1)
    alpha = np.clip(1 - across, 0, 1) ** 1.4
    core = np.clip(1 - across * 2.2, 0, 1)
    rgb = np.stack([np.full_like(U, 1.0)] * 3, -1) * (0.75 + 0.25 * core[..., None])
    return np.dstack([rgb, alpha])


def ink():
    """Dark brush stroke with dry, ragged streaks (ALPHA blend)."""
    w, h = 256, 64
    U, V = grid(w, h)
    streak = value_noise(w, h, 24, 40, 7)
    fine = value_noise(w, h, 96, 64, 11)
    across = np.abs(V * 2 - 1)
    ragged = 0.78 + 0.18 * value_noise(w, h, 32, 1, 3)
    body = np.clip((ragged - across) / 0.12, 0, 1)
    dry = np.clip((streak * 0.7 + fine * 0.3 - 0.18 - U * 0.35) / 0.25, 0, 1)
    alpha = body * dry
    tone = 0.05 + 0.08 * fine
    rgb = np.dstack([tone * 0.8, tone * 0.85, tone * 1.25])
    return np.dstack([rgb, alpha])


def fire():
    """Hot streaks, white core to orange edge (ADDITIVE)."""
    w, h = 256, 64
    U, V = grid(w, h)
    across = np.abs(V * 2 - 1)
    flick = value_noise(w, h, 16, 6, 21)
    tongues = value_noise(w, h, 40, 10, 22)
    heat = np.clip(1 - across * (1.1 + 0.6 * (1 - flick)), 0, 1) * (0.55 + 0.45 * tongues)
    heat = heat ** 1.2
    r = np.clip(heat * 1.6, 0, 1)
    g = np.clip(heat * 1.15 - 0.15, 0, 1)
    b = np.clip(heat * 1.6 - 1.0, 0, 1)
    return np.dstack([r, g, b, np.clip(heat * 1.4, 0, 1)])


def electric():
    """Four-frame vertical sheet of a jagged arc across U (ADDITIVE, frames(4, fps))."""
    w, fh, frames = 256, 32, 4
    out = np.zeros((fh * frames, w, 4))
    for f in range(frames):
        rng = np.random.default_rng(100 + f)
        knots = 33
        ys = rng.uniform(-.55, .55, knots)
        ys[0] = ys[-1] = 0  # tiles along U
        xs = np.linspace(0, 1, knots)
        U, V = grid(w, fh)
        y = np.interp(U[0], xs, ys)
        branch = np.interp(U[0], xs, rng.uniform(-.8, .8, knots)) * (np.sin(U[0] * math.tau * 3 + f) > .4)
        dist = np.abs((V * 2 - 1) - y[None, :])
        dist2 = np.abs((V * 2 - 1) - branch[None, :]) + (branch[None, :] == 0) * 9
        core = np.exp(-(dist / 0.05) ** 2) + 0.55 * np.exp(-(dist2 / 0.04) ** 2)
        glow = np.exp(-(dist / 0.25) ** 2) * 0.5
        e = np.clip(core + glow, 0, 1)
        rgb = np.dstack([np.clip(e * 0.7 + core * 0.4, 0, 1), np.clip(e * 0.85 + core * 0.3, 0, 1), np.clip(e * 1.2, 0, 1)])
        out[f * fh:(f + 1) * fh] = np.dstack([rgb, e])
    return out


def runes():
    """Tiling band of geometric glyphs between two rails (REPEAT mapping, UV scrolling)."""
    w, h = 128, 32
    img = np.zeros((h, w, 4))
    U, V = grid(w, h)
    rails = np.exp(-((np.abs(V * 2 - 1) - 0.82) / 0.05) ** 2)
    glyph = np.zeros((h, w))
    rng = np.random.default_rng(5)
    cells = 4
    for c in range(cells):
        x0 = c * w // cells
        cw = w // cells
        for _ in range(4):
            kind = rng.integers(0, 3)
            ax, ay = rng.uniform(.2, .8), rng.uniform(.25, .75)
            bx, by = rng.uniform(.2, .8), rng.uniform(.25, .75)
            for i in range(cw):
                for j in range(h):
                    px, py = (i + .5) / cw, (j + .5) / h
                    if kind == 0:  # segment
                        dx, dy = bx - ax, by - ay
                        t = max(0, min(1, ((px - ax) * dx + (py - ay) * dy) / (dx * dx + dy * dy + 1e-9)))
                        d = math.hypot(px - ax - t * dx, (py - ay - t * dy) * h / cw)
                    elif kind == 1:  # ring
                        d = abs(math.hypot(px - .5, (py - .5) * h / cw) - .22)
                    else:  # dot
                        d = math.hypot(px - ax, (py - ay) * h / cw) - .04
                    glyph[j, x0 + i] = max(glyph[j, x0 + i], math.exp(-(max(d, 0) / .035) ** 2))
    a = np.clip(glyph + rails, 0, 1)
    img[..., 0] = 1
    img[..., 1] = 1
    img[..., 2] = 1
    img[..., 3] = a
    return img


def slash():
    """Premultiplied crescent: dark covering rim, glowing core (PREMULTIPLIED)."""
    w, h = 256, 64
    U, V = grid(w, h)
    across = V * 2 - 1
    streak = value_noise(w, h, 20, 24, 31)
    edge = np.clip((0.95 - np.abs(across)) / 0.1, 0, 1)
    cover = edge * np.clip(1.15 - U, 0, 1) * (0.6 + 0.4 * streak)
    core = np.exp(-((across + 0.25) / 0.22) ** 2) * (0.7 + 0.3 * streak) * np.clip(1.2 - U * 1.1, 0, 1)
    # Premultiplied: rgb already includes coverage; core light adds where alpha is low.
    alpha = np.clip(cover * 0.85 - core * 0.6, 0, 1)
    rgb = np.dstack([0.02 * alpha + core * 1.0, 0.02 * alpha + core * 0.35, 0.05 * alpha + core * 0.9])
    return np.dstack([np.clip(rgb, 0, 1), alpha])


if __name__ == '__main__':
    save(soft(), ENGINE, 'soft.png')
    save(ink(), SAMPLE, 'ink.png')
    save(fire(), SAMPLE, 'fire.png')
    save(electric(), SAMPLE, 'electric.png')
    save(runes(), SAMPLE, 'runes.png')
    save(slash(), SAMPLE, 'slash.png')
    print('trail textures written')
