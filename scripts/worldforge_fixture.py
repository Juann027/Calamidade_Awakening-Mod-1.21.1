"""Build a local, untracked probe from the Studio exporter's actual compiled runtime."""
import argparse
import base64
import json
import re
import zipfile
from pathlib import Path

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("studio", type=Path, help="Read-only WorldForge Studio 1.2.0 checkout")
parser.add_argument("--retarget", action="store_true", help="Pin this fixture only to the current engine")
args = parser.parse_args()
packages = args.studio / "packages"
runtime = json.loads((packages / "calamidade/src/runtime.json").read_text(encoding="utf-8"))
exporter = (packages / "project-core/src/calamidadeAddon.ts").read_text(encoding="utf-8")
metadata = exporter.split("const metadata = `", 1)[1].split("`;", 1)[0]
if 'versionRange="[0.17.1]"' not in metadata:
    raise ValueError("Review new exporter metadata before running the 1.2.0 probe")
repo = Path(__file__).resolve().parents[1]
version = "0.17.1"
if args.retarget:
    version = re.search(r"^version = '([^']+)'", (repo / "build.gradle").read_text(encoding="utf-8"), re.M)[1]
    metadata = metadata.replace("[0.17.1]", "[" + version + "]")
scene = dict(id="probe", dimension="minecraft:overworld", color=0x55CCFF, skyTop=0x182840,
             horizon=0x6688AA, stars=32, duration=120, radius=12, crater=3, sky=True, light=True,
             fog=True, worldEvent=True, boss=True, geometry="", texture="", modelMode="")
target = repo / "build" / "worldforge-probe" / ("wf-probe-" + version + ".jar")
target.parent.mkdir(exist_ok=True, parents=True)
with zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED) as jar:
    jar.writestr("META-INF/neoforge.mods.toml", metadata)
    jar.writestr("worldforge-scenes.json", json.dumps({"namespace": "wfprobe", "scenes": [scene]}))
    for path, content in runtime.items():
        if not re.fullmatch(r"studio/worldforge/WorldForgeScenes(?:\$[A-Za-z0-9_]+)?\.class", path):
            raise ValueError("Unexpected exporter class " + path)
        jar.writestr(path, base64.b64decode(content, validate=True))
print(target)
