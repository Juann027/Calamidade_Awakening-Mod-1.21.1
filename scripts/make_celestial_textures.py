#!/usr/bin/env python3
"""Regenerates the original demonstration textures of the VFX Sample Celestial Laboratory (engine 0.16.1).

Byte-identical on every run (fixed seeds, no timestamps). Output:
examples/vfx-sample/src/main/resources/assets/vfxsample/textures/sky/celestial/*.png

Layouts follow the vanilla conventions so a replacement is a drop-in: the visible disc fills the middle half of the
image (disc radius 0.5 of the half-size), a phase sheet is 4 x 2 cells like moon_phases.png.
"""
import math
import random
from pathlib import Path
from PIL import Image

OUT = Path(__file__).resolve().parent.parent / "examples/vfx-sample/src/main/resources/assets/vfxsample/textures/sky/celestial"


def save(img, name):
    OUT.mkdir(parents=True, exist_ok=True)
    img.save(OUT / name, format="PNG", optimize=False, compress_level=9)


def clamp(v):
    return max(0, min(255, int(round(v))))


def soft_sun():
    """Subtle vanilla-style pixel-art sun (32 x 32): warm square-ish disc, the middle half, a 1-px rim."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    px = img.load()
    for y in range(32):
        for x in range(32):
            dx, dy = abs(x - 15.5), abs(y - 15.5)
            d = max(dx, dy) * .7 + math.hypot(dx, dy) * .3
            if d <= 7.5:
                core = 1 - d / 7.5
                px[x, y] = (255, clamp(226 + 29 * core), clamp(120 + 110 * core), 255)
            elif d <= 8.6:
                px[x, y] = (255, 190, 90, 255)
    return img


def disc_shade(u, v, r):
    return max(0.0, 1 - (u * u + v * v) / (r * r))


def soft_moon_phases():
    """Subtle vanilla-layout moon (128 x 64, 4 x 2 cells of 32): cool pale disc, darker maria, the 8 phases lit."""
    img = Image.new("RGBA", (128, 64), (0, 0, 0, 0))
    px = img.load()
    rnd = random.Random(1601)
    maria = [(rnd.uniform(-4, 4), rnd.uniform(-4, 4), rnd.uniform(1.5, 3)) for _ in range(5)]
    for phase in range(8):
        cx, cy = (phase % 4) * 32, (phase // 4) * 32
        # Vanilla order: 0 full, 4 new; lit fraction follows the waning then waxing terminator.
        k = math.cos(phase / 8 * 2 * math.pi)
        for y in range(32):
            for x in range(32):
                u, v = x - 15.5, y - 15.5
                r = math.hypot(u, v)
                if r > 8:
                    continue
                # Terminator: an ellipse x = k * sqrt(r^2 - v^2) moving across the disc.
                half = math.sqrt(max(64 - v * v, 0))
                edge = k * half
                lit = (u >= -edge) if phase < 4 else (u <= edge)
                if phase == 0:
                    lit = True
                if phase == 4:
                    lit = False
                dark = any(math.hypot(u - mx, v - my) < mr for mx, my, mr in maria)
                base = 205 if not dark else 165
                if lit:
                    px[cx + x, cy + y] = (clamp(base - 10), clamp(base), clamp(base + 30), 255)
                else:
                    px[cx + x, cy + y] = (14, 16, 26, 255)
    return img


def ember_sun():
    """Dramatic dying crimson sun (256 x 256, smooth): limb darkening, dark spots, flames at the rim."""
    n = 256
    img = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    px = img.load()
    rnd = random.Random(42)
    spots = [(rnd.uniform(-.6, .6), rnd.uniform(-.6, .6), rnd.uniform(.05, .14)) for _ in range(9)]
    waves = [(rnd.uniform(0, 6.28), rnd.randint(5, 13), rnd.uniform(.02, .05)) for _ in range(6)]
    for y in range(n):
        for x in range(n):
            u, v = (x + .5) / n * 2 - 1, (y + .5) / n * 2 - 1
            r = math.hypot(u, v) / .5          # 1 at the disc edge
            a = math.atan2(v, u)
            rim = 1 + sum(amp * math.sin(a * k + ph) for ph, k, amp in waves)
            if r <= 1:
                limb = (1 - r * r) ** .35
                spot = 1.0
                for sx, sy, sr in spots:
                    d = math.hypot(u / .5 - sx, v / .5 - sy) / sr
                    if d < 1:
                        spot = min(spot, .35 + .65 * d * d)
                col = (255 * (.55 + .45 * limb) * spot, 120 * limb * spot + 20, 60 * limb * limb * spot)
                px[x, y] = (clamp(col[0]), clamp(col[1]), clamp(col[2]), 255)
            elif r <= 1.6 * rim:
                f = max(0.0, 1 - (r - 1) / (.6 * rim))
                px[x, y] = (clamp(255 * f), clamp(70 * f * f), clamp(20 * f), clamp(255 * f ** 1.6))
    return img


def crystal_moon_phases():
    """Fantasy crystal moon, custom 4 x 1 phase sheet (512 x 128): full, waning, new rim, waxing."""
    cell = 128
    img = Image.new("RGBA", (cell * 4, cell), (0, 0, 0, 0))
    px = img.load()
    for phase in range(4):
        k = [1.0, .3, -1.0, -.3][phase]
        for y in range(cell):
            for x in range(cell):
                u, v = (x + .5) / cell * 2 - 1, (y + .5) / cell * 2 - 1
                r = math.hypot(u, v) / .5
                if r > 1.08:
                    continue
                facet = abs(math.sin(u * 9 + v * 4)) * .5 + abs(math.sin(v * 11 - u * 3)) * .5
                half = math.sqrt(max(.25 - v * v, 0))
                lit = u >= -k * half if phase != 2 else False
                if r > 1:
                    px[phase * cell + x, y] = (150, 90, 255, clamp(200 * (1.08 - r) / .08))
                elif lit:
                    px[phase * cell + x, y] = (clamp(150 + 80 * facet), clamp(110 + 60 * facet), 255, 255)
                else:
                    edge = 1 if r > .9 else 0
                    px[phase * cell + x, y] = (clamp(40 + 90 * edge), clamp(20 + 50 * edge), clamp(70 + 150 * edge), 255)
    return img


def pulse_sheet():
    """Animated plasma star, vertical sheet of 8 frames (128 x 1024): rotating arms and a breathing core."""
    cell, frames = 128, 8
    img = Image.new("RGBA", (cell, cell * frames), (0, 0, 0, 0))
    px = img.load()
    for f in range(frames):
        t = f / frames * 2 * math.pi
        for y in range(cell):
            for x in range(cell):
                u, v = (x + .5) / cell * 2 - 1, (y + .5) / cell * 2 - 1
                r = math.hypot(u, v) / .5
                a = math.atan2(v, u)
                arms = .5 + .5 * math.cos(a * 3 + t + r * 4)
                if r <= 1:
                    core = (1 - r) ** .5 * (.85 + .15 * math.sin(t))
                    px[x, f * cell + y] = (clamp(120 + 135 * core), clamp(200 + 55 * core), 255, 255)
                elif r <= 2:
                    g = (2 - r) * arms
                    px[x, f * cell + y] = (clamp(90 * g), clamp(200 * g), clamp(255 * g), clamp(255 * g))
    return img


def void_moon():
    """Black moon with a thin cold rim (128 x 128) for the ALPHA blend: it covers the sky behind it."""
    n = 128
    img = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    px = img.load()
    for y in range(n):
        for x in range(n):
            u, v = (x + .5) / n * 2 - 1, (y + .5) / n * 2 - 1
            r = math.hypot(u, v) / .5
            if r <= 1:
                rim = max(0.0, (r - .9) / .1)
                px[x, y] = (clamp(10 + 120 * rim), clamp(12 + 170 * rim), clamp(20 + 235 * rim), 255)
            elif r <= 1.1:
                px[x, y] = (120, 170, 255, clamp(255 * (1.1 - r) / .1))
    return img


if __name__ == "__main__":
    save(soft_sun(), "soft_sun.png")
    save(soft_moon_phases(), "soft_moon_phases.png")
    save(ember_sun(), "ember_sun.png")
    save(crystal_moon_phases(), "crystal_moon_phases.png")
    save(pulse_sheet(), "pulse_sheet.png")
    save(void_moon(), "void_moon.png")
    print("wrote", sorted(p.name for p in OUT.glob("*.png")))
