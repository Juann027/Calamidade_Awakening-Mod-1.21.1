#!/usr/bin/env python3
"""Calamidade Compute Engine, phase A: writes a vanilla data pack with reproducible server-load scenarios.

The scenarios use only vanilla commands, so the same pack measures plain NeoForge, NeoForge + Calamidade and later
CCE modes in the same world. Measure with the vanilla `/tick query` (average and percentile tick times) and, where
installed, spark. Protocol: engineering-knowledge/benchmarks/in-game-matrix.md.

Usage: python3 scripts/compute/make_bench_datapack.py <world>/datapacks
Then in game: /reload, then /function cce_bench:help

Everything is placed around the fixed area x 10000..10200, z 10000..10200 (y 100 platforms) so it does not touch the
spawn. Every summoned entity carries the tag cce_bench; /function cce_bench:clear removes the scenarios.
Written for Minecraft 1.21.1 (data pack format 48, folder name `function`). Not run in game by the session that
wrote it: check the first run against the protocol.
"""
import json
import sys
from pathlib import Path

NS = "cce_bench"
BASE_X, BASE_Z, Y = 10000, 10000, 100
ENTITY_COUNTS = (100, 500, 1000, 2000)


def pen(x0, z0, size):
    """A glass-walled stone platform with an opaque stone roof, size x size inside."""
    x1, z1 = x0 + size + 1, z0 + size + 1
    return [
        f"fill {x0} {Y - 1} {z0} {x1} {Y - 1} {z1} minecraft:stone",
        f"fill {x0} {Y} {z0} {x1} {Y + 3} {z1} minecraft:glass hollow",
        f"fill {x0} {Y + 4} {z0} {x1} {Y + 4} {z1} minecraft:stone",  # opaque: keeps zombies out of daylight
    ]


def entities(kind, count, x0, z0):
    """count mobs spread on a grid inside a pen sized for about 4 blocks per mob."""
    side = 1
    while side * side < count * 4:
        side += 1
    lines = [f"forceload add {x0} {z0} {x0 + side + 1} {z0 + side + 1}"] + pen(x0, z0, side)
    step = max(1, side * side // count)
    placed = 0
    for i in range(0, side * side, step):
        if placed == count:
            break
        x, z = x0 + 1 + i % side, z0 + 1 + i // side
        lines.append(f"summon minecraft:{kind} {x}.5 {Y} {z}.5 {{Tags:[\"cce_bench\"],PersistenceRequired:1b}}")
        placed += 1
    lines.append(f"tellraw @s {json.dumps({'text': f'[cce_bench] {placed} {kind} at {x0} {Y} {z0}'})}")
    return lines


def hoppers(count, x0, z0):
    """count hoppers in rows of 64 feeding each other, with items to move: block entity load."""
    lines = []
    rows = (count + 63) // 64
    lines.append(f"forceload add {x0} {z0} {x0 + 70} {z0 + rows * 2 + 2}")
    for r in range(rows):
        z = z0 + r * 2
        n = min(64, count - r * 64)
        lines.append(f"fill {x0} {Y - 1} {z} {x0 + n} {Y - 1} {z} minecraft:stone")
        for i in range(n):
            lines.append(f"setblock {x0 + i} {Y} {z} minecraft:hopper[facing=east]")
        lines.append(f"setblock {x0 + n} {Y} {z} minecraft:chest")
        lines.append(
            f"item replace block {x0} {Y} {z} container.0 with minecraft:cobblestone 64")
    lines.append(f"tellraw @s {json.dumps({'text': f'[cce_bench] {count} hoppers at {x0} {Y} {z0}'})}")
    return lines


def main():
    if len(sys.argv) != 2:
        print(__doc__)
        sys.exit(2)
    root = Path(sys.argv[1]) / "cce_bench"
    fn = root / "data" / NS / "function"
    fn.mkdir(parents=True, exist_ok=True)
    (root / "pack.mcmeta").write_text(json.dumps(
        {"pack": {"pack_format": 48, "description": "Calamidade Compute Engine phase A load scenarios"}}, indent=2) + "\n")

    files = {}
    for kind in ("cow", "zombie", "villager"):
        for i, n in enumerate(ENTITY_COUNTS):
            files[f"entities/{kind}_{n}"] = entities(kind, n, BASE_X + i * 110, BASE_Z + ("cow", "zombie", "villager").index(kind) * 110)
    files["block_entities/hoppers_512"] = hoppers(512, BASE_X, BASE_Z + 400)
    files["random_ticks/fast"] = ["gamerule randomTickSpeed 30", "tellraw @s {\"text\":\"[cce_bench] randomTickSpeed 30\"}"]
    files["random_ticks/default"] = ["gamerule randomTickSpeed 3"]
    files["clear"] = [
        "kill @e[tag=cce_bench]",
        f"forceload remove {BASE_X - 10} {BASE_Z - 10} {BASE_X + 500} {BASE_Z + 500}",
        "gamerule randomTickSpeed 3",
        "tellraw @s {\"text\":\"[cce_bench] cleared entities and force-loads; the built blocks stay\"}",
    ]
    files["freeze_daylight"] = ["gamerule doDaylightCycle false", "gamerule doWeatherCycle false", "time set noon",
                                "weather clear", "gamerule doMobSpawning false"]
    files["help"] = [
        "tellraw @s {\"text\":\"[cce_bench] 1) /function cce_bench:freeze_daylight 2) tp to 10000 110 10000 "
        "3) one scenario, e.g. /function cce_bench:entities/zombie_500 4) wait 60 s 5) /tick query (repeat 3x) "
        "6) /function cce_bench:clear. Protocol: engineering-knowledge/benchmarks/in-game-matrix.md\"}",
    ]
    for name, lines in files.items():
        path = fn / f"{name}.mcfunction"
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text("\n".join(lines) + "\n")
    print(f"Wrote {len(files)} functions to {root}")


if __name__ == "__main__":
    main()
