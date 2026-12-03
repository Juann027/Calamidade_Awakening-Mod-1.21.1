#!/usr/bin/env python3
"""0.16.8: regenerates the engine's default particle texture (byte-identical, Pillow).

textures/particle/soft.png: a 16 x 16 soft round dot (white, alpha falls off smoothly to the edge), the default of
ParticleEmitter without a texture. Original asset of this project.
"""
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "src/main/resources/assets/calamidade_awakening/textures/particle/soft.png"


def soft(size=16):
    img = Image.new("RGBA", (size, size))
    c = (size - 1) / 2
    for y in range(size):
        for x in range(size):
            d = (((x - c) ** 2 + (y - c) ** 2) ** .5) / (size / 2)
            a = max(0.0, 1.0 - d)
            a = a * a * (3 - 2 * a)
            img.putpixel((x, y), (255, 255, 255, round(a * 255)))
    return img


if __name__ == "__main__":
    OUT.parent.mkdir(parents=True, exist_ok=True)
    soft().save(OUT, optimize=False)
    print(OUT)
