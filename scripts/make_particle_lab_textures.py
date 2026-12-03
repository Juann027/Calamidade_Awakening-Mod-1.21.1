#!/usr/bin/env python3
"""Regenerates the original Particle Laboratory textures (VFX Sample 1.16.5, engine 0.16.8), byte-identical.

Writes examples/vfx-sample/src/main/resources/assets/vfxsample/textures/particle/:
  spark.png        16 x 16  a hot four-ray glint, white on transparent (velocity-aligned sparks)
  smoke_sheet.png  64 x 32  4 x 2 sheet, 8 frames of a puff that swells and frays (lifetime animation)
  ember_sheet.png  32 x 8   4 x 1 sheet of 8-pixel ember shapes (one random frame per particle, pixelated)
Pure procedural art (Pillow, a fixed seed); no third-party image is used. White, so ParticleEmitter colors tint it.
"""
import math
import random
from pathlib import Path
from PIL import Image

OUT = Path(__file__).resolve().parent.parent / "examples/vfx-sample/src/main/resources/assets/vfxsample/textures/particle"


def smooth(a):
    a = max(0.0, min(1.0, a))
    return a * a * (3 - 2 * a)


def spark(n=16):
    img = Image.new("RGBA", (n, n))
    c = (n - 1) / 2
    for y in range(n):
        for x in range(n):
            dx, dy = (x - c) / (n / 2), (y - c) / (n / 2)
            r = math.hypot(dx, dy)
            core = smooth(1 - r / .35)
            rays = max(smooth(1 - abs(dx) / .12) * smooth(1 - abs(dy)), smooth(1 - abs(dy) / .12) * smooth(1 - abs(dx)))
            a = max(core, rays * .85)
            img.putpixel((x, y), (255, 255, 255, round(a * 255)))
    return img


def smoke(cols=4, rows=2, n=16):
    rnd = random.Random(1685)
    blobs = [(rnd.uniform(-.35, .35), rnd.uniform(-.35, .35), rnd.uniform(.25, .45)) for _ in range(7)]
    img = Image.new("RGBA", (cols * n, rows * n))
    frames = cols * rows
    for f in range(frames):
        t = f / (frames - 1)
        ox, oy = (f % cols) * n, (f // cols) * n
        for y in range(n):
            for x in range(n):
                u, v = (x + .5) / n * 2 - 1, (y + .5) / n * 2 - 1
                d = 0.0
                for bx, by, br in blobs:
                    rr = br * (.7 + .5 * t)
                    d = max(d, smooth(1 - math.hypot(u - bx * (1 + t), v - by * (1 + t)) / rr))
                edge = smooth(1 - math.hypot(u, v))
                fray = 1 - t * .55 * (1 - smooth(1 - math.hypot(u, v) / .6))
                a = d * edge * fray
                img.putpixel((ox + x, oy + y), (255, 255, 255, round(a * 255)))
    return img


def embers(cols=4, n=8):
    shapes = [
        ["...##...", "..####..", ".######.", "########", "########", ".######.", "..####..", "...##..."],
        ["........", "...##...", "..####..", ".######.", ".######.", "..####..", "...##...", "........"],
        ["........", "........", "...##...", "..####..", "..####..", "...##...", "........", "........"],
        ["........", "..#..#..", "...##...", ".######.", "..####..", "...##...", "..#..#..", "........"],
    ]
    img = Image.new("RGBA", (cols * n, n))
    for f, rows in enumerate(shapes):
        for y, row in enumerate(rows):
            for x, ch in enumerate(row):
                if ch == "#":
                    edge = x in (0, n - 1) or y in (0, n - 1) or row[max(0, x - 1)] == "." or row[min(n - 1, x + 1)] == "."
                    img.putpixel((f * n + x, y), (255, 255, 255, 170 if edge else 255))
    return img


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    for name, image in (("spark.png", spark()), ("smoke_sheet.png", smoke()), ("ember_sheet.png", embers())):
        image.save(OUT / name, optimize=False)
        print(OUT / name)
