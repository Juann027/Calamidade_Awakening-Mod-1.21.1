#!/usr/bin/env python3
"""Regenerates the original Blockbench-compatible assets of the VFX Sample Model Laboratory (engine 0.17.0).

Byte-identical on every run (fixed seeds, sorted keys, no timestamps). Every model is original and built here from
cubes, so the files are exactly what Blockbench exports for a "Bedrock Entity" / "GeckoLib" project:

  assets/vfxsample/geo/sky/<name>.geo.json                format 1.12.0, minecraft:geometry
  assets/vfxsample/animations/sky/<name>.animation.json   format 1.8.0
  assets/vfxsample/textures/sky/models/<name>.png         albedo (and <name>_glow.png emissive maps)
  assets/vfxsample/textures/sky/models/<name>_far.png     far fallback image (a baked front view)
  assets/vfxsample/calamidade/impostors/<name>.json       impostor fallback (8 baked yaw views), station and satellite
  assets/vfxsample/textures/sky/impostors/<name>_p0.png

Geometry lives under geo/, not models/: Minecraft parses every JSON under models/ as a block model.
Both UV modes are exercised: box UV (with mirror) on the satellite, per-face UV everywhere else.
"""
import json
import math
import random
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent / "examples/vfx-sample/src/main/resources/assets/vfxsample"
GEO, ANIM, TEX = ROOT / "geo/sky", ROOT / "animations/sky", ROOT / "textures/sky/models"
IMP, IMP_TEX = ROOT / "calamidade/impostors", ROOT / "textures/sky/impostors"
TILE = 16


# ---------------------------------------------------------------------------------------------------- files

def write_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2, sort_keys=False) + "\n", encoding="utf-8")


def save(img, path):
    path.parent.mkdir(parents=True, exist_ok=True)
    img.save(path, format="PNG", optimize=False, compress_level=9)


def clamp(v):
    return max(0, min(255, int(round(v))))


# ---------------------------------------------------------------------------------------------------- textures

class Atlas:
    """A texture made of 16 x 16 tiles; tile(name) paints one and returns its per-face UV."""

    def __init__(self, size, seed):
        self.img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        self.glow = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        self.size = size
        self.next = 0
        self.tiles = {}
        self.rng = random.Random(seed)

    def tile(self, name, paint, glow=None):
        if name in self.tiles:
            return self.tiles[name]
        per_row = self.size // TILE
        u, v = (self.next % per_row) * TILE, (self.next // per_row) * TILE
        self.next += 1
        px, gx = self.img.load(), self.glow.load()
        for y in range(TILE):
            for x in range(TILE):
                px[u + x, v + y] = paint(x, y, self.rng)
                if glow:
                    gx[u + x, v + y] = glow(x, y, self.rng)
        self.tiles[name] = (u, v)
        return (u, v)

    def region(self, u, v, w, h, paint):
        px = self.img.load()
        for y in range(h):
            for x in range(w):
                px[u + x, v + y] = paint(x, y, self.rng)


def faces(tile, size=TILE, only=None):
    u, v = tile
    names = only or ["north", "east", "south", "west", "up", "down"]
    return {n: {"uv": [u, v], "uv_size": [size, size]} for n in names}


def solid(r, g, b, noise=10):
    return lambda x, y, rng: (clamp(r + rng.uniform(-noise, noise)), clamp(g + rng.uniform(-noise, noise)),
                              clamp(b + rng.uniform(-noise, noise)), 255)


def panel(base, line):
    def p(x, y, rng):
        edge = x in (0, 15) or y in (0, 15)
        seam = x == 7 or y == 7
        c = line if edge else tuple(clamp(c * (.85 if seam else 1) + rng.uniform(-6, 6)) for c in base)
        return (*c, 255)
    return p


def solar(x, y, rng):
    if x % 4 == 0 or y % 4 == 0:
        return (170, 176, 190, 255)
    t = (x + y) / 30
    return (clamp(30 + 30 * t), clamp(50 + 40 * t), clamp(120 + 70 * t + rng.uniform(-8, 8)), 255)


def gold(x, y, rng):
    wrinkle = math.sin(x * 1.7 + y * .9) * .5 + math.sin(y * 2.3 - x * .4) * .5
    return (clamp(215 + 30 * wrinkle), clamp(160 + 30 * wrinkle), clamp(50 + 20 * wrinkle), 255)


def glass(x, y, rng):
    shine = 1 if (x - y) in (3, 4, 9) else 0
    return (clamp(140 + 100 * shine), clamp(200 + 55 * shine), 255, 120 + 100 * shine)


def windows(x, y, rng):
    lit = y in (5, 6, 9, 10) and x % 3 != 0
    return (40, 46, 60, 255) if lit else (150, 156, 168, 255)


def windows_glow(x, y, rng):
    lit = y in (5, 6, 9, 10) and x % 3 != 0
    return (255, clamp(200 + rng.uniform(-30, 30)), 120, 255) if lit else (0, 0, 0, 0)


# ---------------------------------------------------------------------------------------------------- geometry

def cube(origin, size, uv, rotation=None, pivot=None, inflate=None, mirror=None):
    c = {"origin": [round(o, 4) for o in origin], "size": [round(s, 4) for s in size], "uv": uv}
    if rotation:
        c["rotation"] = [round(r, 4) for r in rotation]
        c["pivot"] = [round(p, 4) for p in (pivot or [0, 0, 0])]
    if inflate:
        c["inflate"] = inflate
    if mirror:
        c["mirror"] = True
    return c


def bone(name, pivot, cubes=None, parent=None, rotation=None, locators=None):
    b = {"name": name}
    if parent:
        b["parent"] = parent
    b["pivot"] = [round(p, 4) for p in pivot]
    if rotation:
        b["rotation"] = rotation
    if cubes:
        b["cubes"] = cubes
    if locators:
        b["locators"] = locators
    return b


def geometry(name, tex, bones, visible=64):
    return {"format_version": "1.12.0", "minecraft:geometry": [{
        "description": {"identifier": "geometry.vfxsample." + name, "texture_width": tex, "texture_height": tex,
                        "visible_bounds_width": visible / 16, "visible_bounds_height": visible / 16,
                        "visible_bounds_offset": [0, 0, 0]},
        "bones": bones}]}


def ring_segments(count, radius, seg, thick, depth, tile, axis="z", center=(0, 0, 0), start=0.0):
    """Cubes around a circle in the plane perpendicular to `axis`, rotated about the circle's center."""
    out = []
    cx, cy, cz = center
    for k in range(count):
        a = start + 360.0 * k / count
        if axis == "z":   # ring in the XY plane
            out.append(cube([cx - seg / 2, cy + radius - thick / 2, cz - depth / 2], [seg, thick, depth], faces(tile),
                            rotation=[0, 0, a], pivot=[cx, cy, cz]))
        elif axis == "y":  # ring in the XZ plane
            out.append(cube([cx - seg / 2, cy - thick / 2, cz + radius - depth / 2], [seg, thick, depth], faces(tile),
                            rotation=[0, a, 0], pivot=[cx, cy, cz]))
        else:             # ring in the YZ plane
            out.append(cube([cx - depth / 2, cy + radius - thick / 2, cz - seg / 2], [depth, thick, seg], faces(tile),
                            rotation=[a, 0, 0], pivot=[cx, cy, cz]))
    return out


# ---------------------------------------------------------------------------------------------------- animation

def keys(pairs, lerp=None):
    out = {}
    for t, v in pairs:
        k = "%g" % t
        out[k] = {"vector": v, "lerp_mode": lerp} if lerp else v
    return out


def animations(clips):
    return {"format_version": "1.8.0", "animations": clips}


# ---------------------------------------------------------------------------------------------------- models

def satellite():
    at = Atlas(128, 11)
    # Box UV for the body (8 x 8 x 8 at 0, 64: a 32 x 16 region) and for the panels (16 x 10 x 0.5 at 64, 0).
    at.region(0, 64, 32, 16, gold)
    at.region(64, 0, 34, 12, solar)
    white = at.tile("white", panel((225, 228, 232), (120, 124, 130)))
    dark = at.tile("dark", solid(60, 64, 72))
    lamp = at.tile("lamp", solid(255, 90, 70, 4), glow=lambda x, y, r: (255, 120, 90, 255))
    bones = [
        bone("body", [0, 0, 0], [cube([-4, -4, -4], [8, 8, 8], [0, 64])],
             locators={"dock": [0, 0, -6]}),
        bone("dish", [0, 4, 0], [cube([-3, 4, -3], [6, 1, 6], faces(white)), cube([-0.5, 5, -0.5], [1, 5, 1], faces(dark)),
                                 cube([-1, 10, -1], [2, 1, 2], faces(lamp))],
             parent="body", locators={"beacon": [0, 11, 0]}),
        bone("panel_left", [4, 0, 0], [cube([4, -0.5, -0.5], [4, 1, 1], faces(dark)),
                                       cube([8, -5, -0.25], [16, 10, 0.5], [64, 0])], parent="body"),
        bone("panel_right", [-4, 0, 0], [cube([-8, -0.5, -0.5], [4, 1, 1], faces(dark)),
                                         cube([-24, -5, -0.25], [16, 10, 0.5], [64, 0], mirror=True)], parent="body"),
        bone("lamp", [0, 10.5, 0], [cube([-1, 10, -1], [2, 1, 2], faces(lamp), inflate=0.25)], parent="dish"),
    ]
    clips = {
        "animation.satellite.idle": {"loop": True, "animation_length": 8, "bones": {
            "panel_left": {"rotation": keys([(0, [0, 0, 0]), (4, [180, 0, 0]), (8, [360, 0, 0])])},
            "panel_right": {"rotation": keys([(0, [0, 0, 0]), (4, [180, 0, 0]), (8, [360, 0, 0])])},
            "dish": {"rotation": keys([(0, [0, -35, 0]), (4, [0, 35, 0]), (8, [0, -35, 0])], "catmullrom")}}},
        "animation.satellite.deploy": {"loop": "hold_on_last_frame", "animation_length": 3, "bones": {
            "panel_left": {"scale": keys([(0, [0.05, 1, 1]), (3, [1, 1, 1])], "catmullrom")},
            "panel_right": {"scale": keys([(0, [0.05, 1, 1]), (3, [1, 1, 1])], "catmullrom")}}},
        "animation.satellite.blink": {"loop": True, "animation_length": 1, "bones": {
            "lamp": {"scale": {"0": {"vector": [1, 1, 1], "lerp_mode": "step"}, "0.5": {"vector": [0.4, 0.4, 0.4], "lerp_mode": "step"},
                               "1": [1, 1, 1]}}}},
    }
    return at, geometry("satellite", 128, bones, 52), animations(clips)


def station():
    at = Atlas(128, 23)
    hull = at.tile("hull", panel((176, 182, 196), (92, 98, 112)))
    ring = at.tile("ring", windows, glow=windows_glow)
    spoke = at.tile("spoke", solid(110, 116, 130))
    dome = at.tile("dome", glass)
    lamp = at.tile("lamp", solid(120, 220, 255, 6), glow=lambda x, y, r: (120, 230, 255, 255))
    bones = [
        bone("hub", [0, 0, 0], [cube([-6, -6, -6], [12, 12, 12], faces(hull)),
                                cube([-2, -2, -14], [4, 4, 8], faces(spoke)),
                                cube([-3, -3, -15], [6, 6, 1], faces(lamp))],
             locators={"dock": [0, 0, -17]}),
        bone("dome", [0, 6, 0], [cube([-4, 6, -4], [8, 3, 8], faces(dome))], parent="hub"),
        bone("ring", [0, 0, 0], ring_segments(16, 24, 10.5, 4, 6, ring) +
             [cube([-1, 6, -1], [2, 16, 2], faces(spoke), rotation=[0, 0, a], pivot=[0, 0, 0]) for a in (0, 90, 180, 270)],
             parent="hub"),
        bone("beacon_a", [0, 28, 0], [cube([-1, 26, -1], [2, 2, 2], faces(lamp))], parent="ring"),
    ]
    clips = {"animation.station.spin": {"loop": True, "animation_length": 24, "bones": {
        "ring": {"rotation": keys([(0, [0, 0, 0]), (12, [0, 0, 180]), (24, [0, 0, 360])])}}}}
    return at, geometry("station", 128, bones, 64), animations(clips)


def planet():
    at = Atlas(128, 37)
    ocean = at.tile("ocean", lambda x, y, r: (clamp(30 + r.uniform(-6, 6)), clamp(80 + 10 * math.sin(x + y)), clamp(160 + r.uniform(-10, 10)), 255))
    land = at.tile("land", lambda x, y, r: ((60, 130, 60, 255) if (math.sin(x * .8) + math.cos(y * .7) + r.uniform(-.4, .4)) > .3
                                            else (40, 90, 170, 255)))
    desert = at.tile("desert", solid(196, 160, 100, 14))
    ice = at.tile("ice", solid(228, 236, 246, 8))
    cloud = at.tile("cloud", lambda x, y, r: (255, 255, 255, 220 if (math.sin(x * .9 + y * .3) + r.uniform(-.5, .5)) > .2 else 0))
    rings = at.tile("rings", lambda x, y, r: (clamp(200 - 8 * (x % 5)), clamp(176 - 6 * (x % 5)), 140, clamp(130 + 60 * ((x // 3) % 2))))
    body = []
    radius = 16
    slabs = 8
    for k in range(slabs):
        y0 = -radius + k * (2 * radius / slabs)
        yc = y0 + radius / slabs
        r = math.sqrt(max(radius * radius - yc * yc, 4))
        tile = ice if k in (0, slabs - 1) else desert if k in (3, 4) and False else (land if k % 2 else ocean)
        h = 2 * radius / slabs
        body.append(cube([-r, y0, -r * .42], [2 * r, h, r * .84], faces(tile)))
        body.append(cube([-r * .42, y0, -r], [r * .84, h, 2 * r], faces(tile)))
        body.append(cube([-r * .72, y0, -r * .72], [r * 1.44, h, r * 1.44], faces(tile if k % 3 else desert)))
    clouds = [cube([-10, 6, -12], [12, 4, 6], faces(cloud), inflate=1.5), cube([2, -6, -13], [10, 4, 5], faces(cloud), inflate=1.5),
              cube([-6, -12, 6], [14, 3, 6], faces(cloud), inflate=1.5)]
    ring_cubes = ring_segments(20, 26, 8.5, 0, 7, rings, axis="y")
    bones = [
        bone("planet", [0, 0, 0], body),
        bone("clouds", [0, 0, 0], clouds, parent="planet"),
        bone("rings", [0, 0, 0], ring_cubes, rotation=[18, 0, 8]),
    ]
    clips = {"animation.planet.turn": {"loop": True, "animation_length": 60, "bones": {
        "planet": {"rotation": keys([(0, [0, 0, 0]), (30, [0, 180, 0]), (60, [0, 360, 0])])},
        "clouds": {"rotation": keys([(0, [0, 0, 0]), (30, [0, 90, 0]), (60, [0, 180, 0])])}}}}
    return at, geometry("planet", 128, bones, 64), animations(clips)


def orrery():
    at = Atlas(128, 41)
    brass = at.tile("brass", lambda x, y, r: (clamp(190 + 40 * math.sin(x * .7)), clamp(140 + 30 * math.sin(x * .7)), 60, 255))
    steel = at.tile("steel", panel((150, 160, 180), (90, 96, 110)))
    copper = at.tile("copper", solid(190, 100, 60, 10))
    core = at.tile("core", solid(255, 200, 120, 4), glow=lambda x, y, r: (255, clamp(170 + 60 * math.sin(x + y)), 90, 255))
    bones = [
        bone("outer", [0, 0, 0], ring_segments(14, 18, 8.5, 2, 2, brass, axis="z")),
        bone("middle", [0, 0, 0], ring_segments(12, 13, 7.5, 2, 2, steel, axis="y"), parent="outer"),
        bone("inner", [0, 0, 0], ring_segments(10, 8, 5.5, 2, 2, copper, axis="x"), parent="middle"),
        bone("core", [0, 0, 0], [cube([-3, -3, -3], [6, 6, 6], faces(core)), cube([-3, -3, -3], [6, 6, 6], faces(core), rotation=[45, 45, 0], pivot=[0, 0, 0])],
             parent="inner", locators={"spark": [0, 0, 0]}),
    ]
    clips = {
        "animation.orrery.spin": {"loop": True, "animation_length": 6, "bones": {
            "outer": {"rotation": keys([(0, [0, 0, 0]), (3, [0, 180, 0]), (6, [0, 360, 0])])},
            "middle": {"rotation": keys([(0, [0, 0, 0]), (2, [120, 0, 0]), (4, [240, 0, 0]), (6, [360, 0, 0])])},
            "inner": {"rotation": keys([(0, [0, 0, 0]), (1.5, [0, 0, -90]), (3, [0, 0, -180]), (4.5, [0, 0, -270]), (6, [0, 0, -360])])}}},
        "animation.orrery.pulse": {"loop": True, "animation_length": 2, "bones": {
            "core": {"scale": keys([(0, [1, 1, 1]), (1, [1.5, 1.5, 1.5]), (2, [1, 1, 1])], "catmullrom")}}},
    }
    return at, geometry("orrery", 128, bones, 48), animations(clips)


def leviathan():
    at = Atlas(128, 53)
    skin = at.tile("skin", lambda x, y, r: (clamp(46 + 20 * (y / 16) + r.uniform(-5, 5)), clamp(70 + 40 * (y / 16)),
                                            clamp(110 + 50 * (y / 16) + r.uniform(-5, 5)), 255))
    belly = at.tile("belly", solid(170, 196, 214, 8))
    fin = at.tile("fin", lambda x, y, r: (clamp(80 + 6 * (x % 4)), clamp(120 + 6 * (x % 4)), 170, 255))
    eye = at.tile("eye", solid(140, 255, 230, 4), glow=lambda x, y, r: (110, 255, 220, 255))
    spots = at.tile("spots", lambda x, y, r: (90, 240, 255, 255) if (x * 7 + y * 3) % 11 == 0 else (46, 76, 120, 255),
                    glow=lambda x, y, r: (90, 240, 255, 255) if (x * 7 + y * 3) % 11 == 0 else (0, 0, 0, 0))
    # Head at -z (the model's front), tail toward +z; each segment is the child of the one before.
    widths = [12, 13, 12, 10, 7, 5]
    bones = []
    z = -22
    for k, w in enumerate(widths):
        length = 9 if k else 10
        h = w * .8
        cubes = [cube([-w / 2, -h / 2, z], [w, h, length], faces(skin if k % 2 == 0 else spots)),
                 cube([-w / 2 + 1, -h / 2 - 1, z + 1], [w - 2, 1, length - 2], faces(belly))]
        locs = None
        if k == 0:
            cubes.append(cube([-w / 2 - 0.5, 0, z + 2], [1, 2, 2], faces(eye)))
            cubes.append(cube([w / 2 - 0.5, 0, z + 2], [1, 2, 2], faces(eye)))
            locs = {"mouth": [0, -1, z - 1]}
        bones.append(bone("seg%d" % k, [0, 0, z + length], cubes, parent=None if k == 0 else "seg%d" % (k - 1), locators=locs))
        z += length
    bones.append(bone("fin_left", [6, -2, -8], [cube([6, -2.5, -11], [12, 1, 6], faces(fin))], parent="seg1"))
    bones.append(bone("fin_right", [-6, -2, -8], [cube([-18, -2.5, -11], [12, 1, 6], faces(fin))], parent="seg1"))
    bones.append(bone("tail", [0, 0, z], [cube([-9, -0.5, z], [18, 1, 6], faces(fin))], parent="seg5"))
    swim = {}
    for k in range(1, 6):
        amp = 4 + 3 * k
        swim["seg%d" % k] = {"rotation": keys([(t, [0, round(amp * math.sin(2 * math.pi * t / 4 - k * .8), 3), 0]) for t in (0, 1, 2, 3, 4)],
                                              "catmullrom")}
    swim["fin_left"] = {"rotation": keys([(0, [0, 0, -20]), (2, [0, 0, 20]), (4, [0, 0, -20])], "catmullrom")}
    swim["fin_right"] = {"rotation": keys([(0, [0, 0, 20]), (2, [0, 0, -20]), (4, [0, 0, 20])], "catmullrom")}
    swim["tail"] = {"rotation": keys([(0, [15, 0, 0]), (2, [-15, 0, 0]), (4, [15, 0, 0])], "catmullrom")}
    clips = {"animation.leviathan.swim": {"loop": True, "animation_length": 4, "bones": swim},
             "animation.leviathan.roar": {"animation_length": 1.5, "bones": {
                 "seg0": {"rotation": keys([(0, [0, 0, 0]), (0.4, [-25, 0, 0]), (1.5, [0, 0, 0])], "catmullrom"),
                          "scale": keys([(0, [1, 1, 1]), (0.4, [1.15, 1.15, 1.15]), (1.5, [1, 1, 1])])}}}}
    return at, geometry("leviathan", 128, bones, 64), animations(clips)


def portal():
    at = Atlas(128, 67)
    stone = at.tile("stone", panel((80, 70, 96), (40, 34, 50)))
    rune = at.tile("rune", lambda x, y, r: (200, 120, 255, 255) if x in (4, 11) or y in (4, 11) else (70, 60, 86, 255),
                   glow=lambda x, y, r: (200, 120, 255, 255) if x in (4, 11) or y in (4, 11) else (0, 0, 0, 0))

    def vortex(x, y, r):
        dx, dy = x - 7.5, y - 7.5
        d = math.hypot(dx, dy) / 8
        a = math.atan2(dy, dx)
        s = .5 + .5 * math.sin(a * 3 + d * 9)
        return (clamp(120 + 120 * s), clamp(60 + 60 * s), 255, clamp(255 * max(0, 1 - d) * (.5 + .5 * s)))
    swirl = at.tile("swirl", vortex)
    frame = ring_segments(16, 20, 8.5, 4, 4, stone, axis="z") + ring_segments(8, 20, 3, 4.6, 4.6, rune, axis="z", start=11.25)
    bones = [
        bone("frame", [0, 0, 0], frame, locators={"center": [0, 0, 0]}),
        bone("vortex", [0, 0, 0], [], parent="frame"),
        bone("vortex_a", [0, 0, 0], [cube([-17, -17, -0.5], [34, 34, 0], faces(swirl, only=["north", "south"]))], parent="vortex"),
        bone("vortex_b", [0, 0, 0], [cube([-13, -13, 0.5], [26, 26, 0], faces(swirl, only=["north", "south"]))], parent="vortex"),
    ]
    clips = {
        "animation.portal.open": {"loop": "hold_on_last_frame", "animation_length": 2, "bones": {
            "vortex": {"scale": keys([(0, [0.01, 0.01, 1]), (1.4, [1.1, 1.1, 1]), (2, [1, 1, 1])], "catmullrom")}}},
        "animation.portal.swirl": {"loop": True, "animation_length": 4, "bones": {
            "vortex_a": {"rotation": keys([(0, [0, 0, 0]), (2, [0, 0, 180]), (4, [0, 0, 360])])},
            "vortex_b": {"rotation": keys([(0, [0, 0, 0]), (2, [0, 0, -180]), (4, [0, 0, -360])])}}},
    }
    return at, geometry("portal", 128, bones, 48), animations(clips)


# ---------------------------------------------------------------------------------------------------- baked views

def euler(rx, ry, rz):
    a, b, c = (math.radians(v) for v in (rx, ry, rz))
    ca, sa, cb, sb, cc, sc = math.cos(a), math.sin(a), math.cos(b), math.sin(b), math.cos(c), math.sin(c)
    return [[cc * cb, cc * sb * sa - sc * ca, cc * sb * ca + sc * sa],
            [sc * cb, sc * sb * sa + cc * ca, sc * sb * ca - cc * sa],
            [-sb, cb * sa, cb * ca]]


def rot(m, p):
    return [sum(m[i][j] * p[j] for j in range(3)) for i in range(3)]


def quads(geo):
    """World-space quads (rest pose, model space like the engine: x mirrored) with the mean color of their UV rect."""
    g = geo["minecraft:geometry"][0]
    bones = {b["name"]: b for b in g["bones"]}

    def chain(b):
        out = []
        while b:
            out.append(b)
            b = bones.get(b.get("parent"))
        return out
    result = []
    for b in g["bones"]:
        for c in b.get("cubes", []):
            o, s = c["origin"], c["size"]
            inf = c.get("inflate", 0)
            x0, x1 = -(o[0] + s[0]) - inf, -o[0] + inf
            y0, y1 = o[1] - inf, o[1] + s[1] + inf
            z0, z1 = o[2] - inf, o[2] + s[2] + inf
            corners = {"north": [(x1, y1, z0), (x0, y1, z0), (x0, y0, z0), (x1, y0, z0)],
                       "south": [(x0, y1, z1), (x1, y1, z1), (x1, y0, z1), (x0, y0, z1)],
                       "east": [(x1, y1, z1), (x1, y1, z0), (x1, y0, z0), (x1, y0, z1)],
                       "west": [(x0, y1, z0), (x0, y1, z1), (x0, y0, z1), (x0, y0, z0)],
                       "up": [(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)],
                       "down": [(x0, y0, z0), (x1, y0, z0), (x1, y0, z1), (x0, y0, z1)]}
            uv = c["uv"]
            for f, pts in corners.items():
                if isinstance(uv, dict):
                    if f not in uv:
                        continue
                    rect = (uv[f]["uv"][0], uv[f]["uv"][1], uv[f]["uv_size"][0], uv[f]["uv_size"][1])
                else:
                    rect = (uv[0], uv[1], max(1, s[0]), max(1, s[1]))
                if c.get("rotation"):
                    r = c["rotation"]
                    m = euler(-r[0], -r[1], r[2])
                    pv = c["pivot"]
                    pv = (-pv[0], pv[1], pv[2])
                    pts = [tuple(a + d for a, d in zip(rot(m, [p[i] - pv[i] for i in range(3)]), pv)) for p in pts]
                for bb in chain(b):
                    if bb.get("rotation"):
                        r = bb["rotation"]
                        m = euler(-r[0], -r[1], r[2])
                        pv = (-bb["pivot"][0], bb["pivot"][1], bb["pivot"][2])
                        pts = [tuple(a + d for a, d in zip(rot(m, [p[i] - pv[i] for i in range(3)]), pv)) for p in pts]
                result.append((pts, rect))
    return result


def mean_color(img, rect):
    u, v, w, h = rect
    u0, u1 = sorted((int(u), int(u + w)))
    v0, v1 = sorted((int(v), int(v + h)))
    px = img.load()
    acc, n = [0, 0, 0, 0], 0
    for y in range(max(0, v0), min(img.height, max(v1, v0 + 1))):
        for x in range(max(0, u0), min(img.width, max(u1, u0 + 1))):
            p = px[x, y]
            for i in range(4):
                acc[i] += p[i]
            n += 1
    return tuple(a / max(n, 1) for a in acc)


def bake_view(geo, img, glow, yaw, size):
    """Orthographic view from the model's front (−z), turned by `yaw` degrees about +y; lambert from the upper left."""
    qs = quads(geo)
    cy, sy = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
    pts_all = []
    tris = []
    for pts, rect in qs:
        turned = [(p[0] * cy + p[2] * sy, p[1], -p[0] * sy + p[2] * cy) for p in pts]
        pts_all += turned
        tris.append((turned, mean_color(img, rect), mean_color(glow, rect)))
    xs = [p[0] for p in pts_all]
    ys = [p[1] for p in pts_all]
    cx, cyy = (min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2
    span = max(max(xs) - min(xs), max(ys) - min(ys)) * 1.08
    out = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    px = out.load()
    depth = [[1e9] * size for _ in range(size)]
    light = (-.45, .6, -.65)
    ll = math.sqrt(sum(v * v for v in light))
    light = tuple(v / ll for v in light)
    for turned, col, gl in tris:
        a, b, c = turned[0], turned[1], turned[2]
        n = (( b[1] - a[1]) * (c[2] - a[2]) - (b[2] - a[2]) * (c[1] - a[1]),
             (b[2] - a[2]) * (c[0] - a[0]) - (b[0] - a[0]) * (c[2] - a[2]),
             (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]))
        nl = math.sqrt(sum(v * v for v in n)) or 1
        n = tuple(v / nl for v in n)
        shade = .35 + .65 * abs(sum(n[i] * light[i] for i in range(3)))
        if col[3] < 8:
            continue
        rgb = tuple(clamp(col[i] * shade + gl[i] * gl[3] / 255) for i in range(3))
        alpha = clamp(col[3])
        scr = [((p[0] - cx) / span * size + size / 2, (cyy - p[1]) / span * size + size / 2, p[2]) for p in turned]
        for tri in ((scr[0], scr[1], scr[2]), (scr[0], scr[2], scr[3])):
            fill(px, depth, size, tri, rgb, alpha)
    return out


def fill(px, depth, size, tri, rgb, alpha):
    (x0, y0, z0), (x1, y1, z1), (x2, y2, z2) = tri
    area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0)
    if abs(area) < 1e-9:
        return
    for y in range(max(0, int(min(y0, y1, y2))), min(size, int(max(y0, y1, y2)) + 1)):
        for x in range(max(0, int(min(x0, x1, x2))), min(size, int(max(x0, x1, x2)) + 1)):
            px_, py_ = x + .5, y + .5
            w0 = ((x1 - px_) * (y2 - py_) - (x2 - px_) * (y1 - py_)) / area
            w1 = ((x2 - px_) * (y0 - py_) - (x0 - px_) * (y2 - py_)) / area
            w2 = 1 - w0 - w1
            if w0 < 0 or w1 < 0 or w2 < 0:
                continue
            z = w0 * z0 + w1 * z1 + w2 * z2
            if z < depth[y][x]:
                old = px[x, y]
                if alpha >= 250:
                    depth[y][x] = z
                    px[x, y] = (*rgb, 255)
                else:
                    a = alpha / 255
                    px[x, y] = tuple(clamp(rgb[i] * a + old[i] * (1 - a)) for i in range(3)) + (clamp(alpha + old[3] * (1 - a)),)


def impostor(name, geo, img, glow):
    frame, small = 64, 16
    page = Image.new("RGBA", (frame * 8, frame), (0, 0, 0, 0))
    lod = Image.new("RGBA", (small * 8, small), (0, 0, 0, 0))
    for k in range(8):
        # View k: the camera at local azimuth 45k (0 = the model's front), so the model turns by -45k.
        v = bake_view(geo, img, glow, -45 * k, frame)
        page.paste(v, (k * frame, 0))
        lod.paste(v.resize((small, small), Image.LANCZOS), (k * small, 0))
    save(page, IMP_TEX / (name + "_p0.png"))
    save(lod, IMP_TEX / (name + "_16_p0.png"))
    write_json(IMP / (name + ".json"), {
        "format": 1, "textures": ["vfxsample:textures/sky/impostors/%s_p0.png" % name], "frame": [frame, frame], "grid": [8, 1],
        "gutter": 0, "views": {"yaw": 8, "pitch": [0], "mirror": False}, "frames": 1, "fps": 8, "play": "loop",
        "pivot": [0.5, 0.5],
        "lod": [{"textures": ["vfxsample:textures/sky/impostors/%s_16_p0.png" % name], "frame": [small, small], "gutter": 0, "below": 12}]})


def main():
    for name, make in (("satellite", satellite), ("station", station), ("planet", planet), ("orrery", orrery),
                       ("leviathan", leviathan), ("portal", portal)):
        atlas, geo, anim = make()
        write_json(GEO / (name + ".geo.json"), geo)
        write_json(ANIM / (name + ".animation.json"), anim)
        save(atlas.img, TEX / (name + ".png"))
        if atlas.glow.getchannel("A").getextrema()[1] > 0:
            save(atlas.glow, TEX / (name + "_glow.png"))
        save(bake_view(geo, atlas.img, atlas.glow, 0, 64), TEX / (name + "_far.png"))
        if name in ("station", "satellite"):
            impostor(name, geo, atlas.img, atlas.glow)
        print("wrote", name)


if __name__ == "__main__":
    main()
