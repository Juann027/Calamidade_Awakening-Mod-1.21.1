#!/usr/bin/env python3
"""Generates the emission mask texture of the VFX Sample 1.15.1 Emission Laboratory (byte-identical on every run).

examples/vfx-sample/src/main/resources/assets/vfxsample/textures/trails/emission_channels.png: an original,
procedural Emission.Mask.CHANNELS texture (U along the trail, V across it, tiles along U):
  red   = core mask: a thin center line broken into energy pulses,
  green = halo mask: a wide band that swells and pinches,
  blue  = body mask: diagonal bands (scrolling them animates the luminous regions),
  alpha = coverage (fully opaque in the center, soft at the edges).
Usage: python3 scripts/make_emission_textures.py
"""
import math
import os
import numpy as np
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SAMPLE = os.path.join(ROOT, 'examples/vfx-sample/src/main/resources/assets/vfxsample/textures/trails')

W, H = 256, 64
u = (np.arange(W) + .5) / W
v = (np.arange(H) + .5) / H
U, V = np.meshgrid(u, v)
across = np.abs(V - .5) * 2  # 0 center .. 1 edge
pulse = .5 + .5 * np.cos(U * 2 * math.pi * 4)
red = np.clip(1 - across / .22, 0, 1) ** 1.5 * (.25 + .75 * pulse ** 2)
swell = .55 + .35 * np.cos(U * 2 * math.pi * 2 + 1.0)
green = np.clip(1 - across / swell, 0, 1) ** 1.2
bands = .5 + .5 * np.cos((U * 6 + V * 1.5) * 2 * math.pi)
blue = np.clip(bands * 1.4 - .2, 0, 1) * np.clip(1 - across, 0, 1) ** .6
alpha = np.clip((1 - across) / .25, 0, 1)
rgba = np.stack([red, green, blue, alpha], axis=-1)
os.makedirs(SAMPLE, exist_ok=True)
img = Image.fromarray(np.clip(rgba * 255 + .5, 0, 255).astype(np.uint8), 'RGBA')
img.save(os.path.join(SAMPLE, 'emission_channels.png'), optimize=False, compress_level=9)
print('wrote', os.path.relpath(os.path.join(SAMPLE, 'emission_channels.png'), ROOT))
