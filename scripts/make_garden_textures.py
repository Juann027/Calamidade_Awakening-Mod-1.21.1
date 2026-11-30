#!/usr/bin/env python3
"""Regenerates the original textures of the VFX Sample Celestial Garden (engine 0.16.2, VFX Sample 1.15.3).

Original artwork made only from math (value noise, bands, lighting); no third-party asset is used or traced. The art
direction is a soft, colorful, storybook sky inspired by the mood of magical modded skies: pastel bodies with gentle 3D
shading, antialiased edges and moderate detail, readable both at 10 and at 60 degrees.

Byte-identical on every run (fixed seeds, no timestamps). Requires Pillow and NumPy. Output:
examples/vfx-sample/src/main/resources/assets/vfxsample/textures/sky/garden/*.png

Two sets: painted bodies (smooth, round, for `Filter.SMOOTH` and `SkySilhouette.DISC`) and a pixel-art set `px_*`
(Vanilla++: square pixels, crisp with `Filter.PIXEL`; a square sun and a square moon on the vanilla layouts) — the
garden uses the pixel set, the luminosity comparison the painted rose moon (only that painted body is written). Layout: every planet fills its square image (disc radius 0.97 of the half-size, a 1.5 % margin for the antialiased
edge), so `SkyImage.disc(.97f)` matches it; the moon phase sheet follows the vanilla 4 x 2 layout (disc in the middle
half of each cell) so it is a drop-in `Celestial.moon()` texture.
"""
import math
from pathlib import Path

import numpy as np
from PIL import Image

OUT = Path(__file__).resolve().parent.parent / "examples/vfx-sample/src/main/resources/assets/vfxsample/textures/sky/garden"
DISC = 0.97


def save(rgba, name):
    OUT.mkdir(parents=True, exist_ok=True)
    arr = np.clip(np.round(rgba * 255), 0, 255).astype(np.uint8)
    Image.fromarray(arr, "RGBA").save(OUT / name, format="PNG", optimize=False, compress_level=9)


def value_noise(shape, cells, seed):
    """Smooth periodic-free value noise in 0..1 sampled on a (h, w) grid with `cells` lattice cells across."""
    rng = np.random.default_rng(seed)
    h, w = shape
    lattice = rng.random((cells + 2, cells + 2))
    y = np.linspace(0, cells, h, endpoint=False)
    x = np.linspace(0, cells, w, endpoint=False)
    yi, xi = np.floor(y).astype(int), np.floor(x).astype(int)
    fy, fx = y - yi, x - xi
    fy, fx = fy * fy * (3 - 2 * fy), fx * fx * (3 - 2 * fx)
    a = lattice[yi][:, xi]
    b = lattice[yi][:, xi + 1]
    c = lattice[yi + 1][:, xi]
    d = lattice[yi + 1][:, xi + 1]
    top = a + (b - a) * fx[None, :]
    bottom = c + (d - c) * fx[None, :]
    return top + (bottom - top) * fy[:, None]


def fbm(shape, cells, seed, octaves=5):
    total, amp, norm = np.zeros(shape), 1.0, 0.0
    for k in range(octaves):
        total += amp * value_noise(shape, cells * 2 ** k, seed + 97 * k)
        norm += amp
        amp *= 0.5
    return total / norm


def sphere(size, radius=DISC):
    """Unit-sphere coordinates of a disc filling the image: x, y (y up), z (toward the viewer), mask with AA edge."""
    c = (np.arange(size) + 0.5) / size * 2 - 1
    x, y = np.meshgrid(c, -c)
    r = np.hypot(x, y) / radius
    px = 2.0 / size / radius
    mask = np.clip((1 - r) / px + 0.5, 0, 1)
    z = np.sqrt(np.clip(1 - r * r, 0, 1))
    return x / radius, y / radius, z, r, mask


def ramp(t, stops):
    """Piecewise-linear color ramp; stops = [(t, (r, g, b)), ...] with colors in 0..1."""
    t = np.clip(t, 0, 1)
    out = np.zeros(t.shape + (3,))
    for (t0, c0), (t1, c1) in zip(stops, stops[1:]):
        k = np.clip((t - t0) / max(t1 - t0, 1e-6), 0, 1)
        sel = (t >= t0) & (t <= t1)
        for ch in range(3):
            out[..., ch] = np.where(sel, c0[ch] + (c1[ch] - c0[ch]) * k, out[..., ch])
    return out


def hexc(h):
    return tuple(int(h[i:i + 2], 16) / 255 for i in (0, 2, 4))


def shade(x, y, z, light=(-0.55, 0.45, 0.70), ambient=0.28, soft=0.55):
    lx, ly, lz = light
    n = math.sqrt(lx * lx + ly * ly + lz * lz)
    lam = np.clip((x * lx + y * ly + z * lz) / n, -1, 1)
    # Wrapped diffuse: a soft, painterly terminator instead of a hard line.
    diffuse = np.clip((lam + soft) / (1 + soft), 0, 1)
    limb = 0.82 + 0.18 * z
    return (ambient + (1 - ambient) * diffuse) * limb


def compose(color, light, mask, alpha_scale=1.0):
    rgba = np.zeros(color.shape[:2] + (4,))
    rgba[..., :3] = np.clip(color * light[..., None], 0, 1)
    rgba[..., 3] = mask * alpha_scale
    return rgba


def giant():
    """Banded gas giant (512): teal, lilac and rose bands with turbulent edges and a soft storm."""
    size = 512
    x, y, z, r, mask = sphere(size)
    lat = np.arcsin(np.clip(y, -1, 1))
    turb = fbm((size, size), 6, 11) - 0.5
    swirl = fbm((size, size), 14, 12) - 0.5
    band = lat * 3.2 + turb * 0.9 + swirl * 0.25 + np.sin(x * 2.5 + lat * 4) * 0.08
    t = (np.sin(band * 2.6) * 0.5 + 0.5) * 0.7 + (fbm((size, size), 3, 13)) * 0.3
    color = ramp(t, [(0, hexc("3c6fa8")), (0.25, hexc("5fc4c0")), (0.48, hexc("c9f0e2")),
                     (0.62, hexc("b79be8")), (0.8, hexc("e7a6cf")), (1, hexc("fbe3f0"))])
    # A rose storm in the southern hemisphere.
    sx, sy = x + 0.28, y + 0.36
    storm = np.exp(-((sx / 0.17) ** 2 + (sy / 0.09) ** 2))
    color = color * (1 - storm[..., None] * 0.7) + np.array(hexc("ff7fa8")) * storm[..., None] * 0.7
    light = shade(x, y, z)
    return compose(color, light, mask)


def ring_halves():
    """Pastel ring around the giant, seen from slightly above, as a back half and a front half (1024 x 512)."""
    w, h = 1024, 512
    cx, cy = (w - 1) / 2, (h - 1) / 2
    yy, xx = np.mgrid[0:h, 0:w]
    tilt = 0.32
    u = (xx - cx) / (w / 2)
    v = (yy - cy) / (h / 2) / tilt * (h / w)
    rr = np.hypot(u, v)
    inner, outer = 0.56, 0.98
    t = (rr - inner) / (outer - inner)
    noise = fbm((1, 4096), 64, 21, 4)[0]
    idx = np.clip((t * 4095).astype(int), 0, 4095)
    lanes = 0.55 + 0.45 * np.sin(t * 46) ** 2 * (0.6 + 0.4 * noise[idx])
    gap = 1 - 0.85 * np.exp(-((t - 0.63) / 0.025) ** 2)
    edge_px = 1.5 / (w / 2) / (outer - inner)
    body = np.clip(t / edge_px, 0, 1) * np.clip((1 - t) / edge_px, 0, 1)
    alpha = np.clip(body * lanes * gap * 0.85, 0, 1)
    color = ramp(t, [(0, hexc("bfe8ff")), (0.35, hexc("f2d8ff")), (0.7, hexc("ffd6e6")), (1, hexc("fff2cc"))])
    back = np.zeros((h, w, 4))
    front = np.zeros((h, w, 4))
    back[..., :3] = color * 0.85
    front[..., :3] = color
    # Back half: above the center line (farther from the viewer); front half below, crossing over the planet.
    smooth = np.clip((yy - cy) / 2.0 + 0.5, 0, 1)
    back[..., 3] = alpha * (1 - smooth)
    front[..., 3] = alpha * smooth
    return back, front


def dark_planet():
    """Dark slate world (256) with faint violet continents: made to carry a bright emissive rim."""
    size = 256
    x, y, z, r, mask = sphere(size)
    n = fbm((size, size), 5, 31)
    land = np.clip((n - 0.52) * 7, 0, 1)
    color = ramp(n, [(0, hexc("0c1222")), (0.5, hexc("1b2340")), (1, hexc("2a2350"))])
    color = color * (1 - land[..., None] * 0.5) + np.array(hexc("3d2f6e")) * land[..., None] * 0.5
    light = shade(x, y, z, ambient=0.55, soft=0.9)
    return compose(color, light, mask)


def pastel_moon(seed, stops, crater_color, size=256):
    x, y, z, r, mask = sphere(size)
    n = fbm((size, size), 4, seed)
    color = ramp(n, stops)
    rng = np.random.default_rng(seed + 1)
    for _ in range(14):
        cx, cy, cr = rng.uniform(-0.75, 0.75), rng.uniform(-0.75, 0.75), rng.uniform(0.05, 0.17)
        d = np.hypot(x - cx, y - cy) / cr
        rim = np.exp(-((d - 1) / 0.15) ** 2) * 0.05
        bowl = np.clip(1 - d, 0, 1) ** 0.6 * 0.35
        color = color * (1 - bowl[..., None]) + np.array(crater_color) * bowl[..., None] + rim[..., None]
    light = shade(x, y, z, ambient=0.42)
    return compose(np.clip(color, 0, 1), light, mask)


def pixelate(rgba, w, h, levels=10, alpha_steps=(0.0, 1.0)):
    """Pixel-art version: box-filtered to w x h (premultiplied), alpha snapped to `alpha_steps`, colors posterized."""
    pre = rgba.copy()
    pre[..., :3] *= pre[..., 3:4]
    img = Image.fromarray(np.clip(np.round(pre * 255), 0, 255).astype(np.uint8), "RGBA").resize((w, h), Image.BOX)
    out = np.asarray(img).astype(np.float64) / 255
    a = out[..., 3]
    rgb = np.where(a[..., None] > 1e-3, out[..., :3] / np.maximum(a[..., None], 1e-3), 0)
    steps = np.array(alpha_steps)
    snapped = steps[np.argmin(np.abs(a[..., None] - steps[None, None, :]), axis=-1)]
    rgb = np.round(np.clip(rgb, 0, 1) * levels) / levels
    res = np.zeros((h, w, 4))
    res[..., :3] = rgb * (snapped[..., None] > 0)
    res[..., 3] = snapped
    return res


def square_body(size, inner, colors, rim, seed):
    """Vanilla-layout square body: an `inner` x `inner` square in the middle of a size x size image, shaded in steps."""
    img = np.zeros((size, size, 4))
    o = (size - inner) // 2
    rng = np.random.default_rng(seed)
    for y in range(inner):
        for x in range(inner):
            # Distance to the square's center in "rings" (Chebyshev), lighter toward the middle like the vanilla sun.
            d = max(abs(x - (inner - 1) / 2), abs(y - (inner - 1) / 2)) / ((inner - 1) / 2)
            k = min(int(d * (len(colors) - 0.01)), len(colors) - 1)
            c = colors[k]
            if rng.random() < 0.08 and 0 < k < len(colors) - 1:
                c = colors[k - 1]
            img[o + y, o + x, :3] = c
            img[o + y, o + x, 3] = 1
    for y in range(inner):
        for x in (0, inner - 1):
            img[o + y, o + x, :3] = rim
            img[o + x, o + y, :3] = rim
    return img


def square_moon_phases():
    """Vanilla-layout pixel moon (4 x 2 cells of 32, a 16 x 16 square in the middle): lavender with darker maria."""
    cell, inner = 32, 16
    sheet = np.zeros((cell * 2, cell * 4, 4))
    rng = np.random.default_rng(81)
    maria = {(int(rng.integers(2, 14)), int(rng.integers(2, 14))) for _ in range(18)}
    speckle = {(int(rng.integers(1, 15)), int(rng.integers(1, 15))) for _ in range(30)}
    light, mid, dark, night = hexc("efe6ff"), hexc("cbb8f2"), hexc("9c86d8"), hexc("1c1730")
    for phase in range(8):
        k = math.cos(phase / 8 * 2 * math.pi)
        r, col = divmod(phase, 4)
        for y in range(inner):
            for x in range(inner):
                u = (x + 0.5) / inner * 2 - 1
                edge = k * 1.0
                lit = (u >= -edge) if phase < 4 else (u <= edge)
                lit = True if phase == 0 else False if phase == 4 else lit
                c = (dark if (x, y) in maria else mid if (x, y) in speckle else light) if lit else night
                if lit and (x in (0, inner - 1) or y in (0, inner - 1)):
                    c = mid
                py, px = r * cell + 8 + y, col * cell + 8 + x
                sheet[py, px, :3] = c
                sheet[py, px, 3] = 1
    return sheet


def sparkle():
    """16 x 16 pixel sparkle: a four-pointed star with a bright 2 x 2 heart (white; Emission colors it)."""
    img = np.zeros((16, 16, 4))
    for i in range(16):
        for j in range(16):
            dx, dy = abs(i - 7.5), abs(j - 7.5)
            arm = (dx < 1 and dy < 7) or (dy < 1 and dx < 7)
            body = dx + dy < 4
            if arm or body:
                v = 1.0 if dx + dy < 2 else 0.85 if body else 0.65
                img[j, i] = (v, v, v, 1)
    return img


def main():
    for stale in OUT.glob("*.png") if OUT.exists() else []:
        stale.unlink()
    back, front = ring_halves()
    # Painted, round body (luminosity comparison: SMOOTH filtering, DISC outline).
    save(pastel_moon(51, [(0, hexc("f0a9c6")), (0.5, hexc("fbcfe0")), (1, hexc("fff0f6"))], hexc("d98aac")), "rose_moon.png")
    # Pixel-art set (Vanilla++): the same art, square pixels, crisp with Filter.PIXEL.
    save(pixelate(giant(), 48, 48), "px_giant.png")
    save(pixelate(back, 96, 48, alpha_steps=(0, .45, .8)), "px_giant_ring_back.png")
    save(pixelate(front, 96, 48, alpha_steps=(0, .45, .8)), "px_giant_ring_front.png")
    save(pixelate(dark_planet(), 32, 32), "px_dark_planet.png")
    save(pixelate(pastel_moon(51, [(0, hexc("f0a9c6")), (0.5, hexc("fbcfe0")), (1, hexc("fff0f6"))], hexc("d98aac")), 24, 24), "px_rose_moon.png")
    save(pixelate(pastel_moon(61, [(0, hexc("e6b070")), (0.5, hexc("f8d9a0")), (1, hexc("fff4d6"))], hexc("c98d50")), 16, 16), "px_amber_moon.png")
    save(pixelate(pastel_moon(71, [(0, hexc("5e8fa8")), (0.5, hexc("9cc8d8")), (1, hexc("d8f0f4"))], hexc("4f7d96")), 12, 12), "px_frost_moon.png")
    save(square_body(32, 16, [hexc("fffbe8"), hexc("ffe6a8"), hexc("ffc78a"), hexc("ff9d86")], hexc("ff8a9a"), 91), "px_sun.png")
    save(square_moon_phases(), "px_moon_phases.png")
    save(sparkle(), "px_sparkle.png")


if __name__ == "__main__":
    main()
