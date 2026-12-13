"""Run two NeoForge clients against a disposable loopback server. See TESTE-REAL.md."""
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import time

repo = Path(__file__).resolve().parents[1]
args_dir = repo / "build/mp-dev"
template = repo / "run/teste-jogo"
version = re.search(r"^version = '([^']+)'", (repo / "build.gradle").read_text(), re.M)[1]
sample_project = repo / "examples/vfx-sample"
sample_version = re.search(r"^version = '([^']+)'", (sample_project / "build.gradle").read_text(), re.M)[1]
sample = sample_project / "build/libs" / f"vfx-sample-{sample_version}.jar"
fixture = repo / "build/worldforge-probe" / ("wf-probe-" + version + ".jar")
root = Path(tempfile.mkdtemp(prefix="pair-", dir=args_dir))
print(root, flush=True)
server = root / "server"
server.mkdir()
shutil.copy(template / "eula.txt", server)
props = (template / "server.properties").read_text()
overrides = {
    "server-ip": "127.0.0.1", "server-port": "25589", "online-mode": "false", "enable-rcon": "false",
    "view-distance": "3", "simulation-distance": "3", "spawn-protection": "0", "max-players": "2",
    "enforce-secure-profile": "false", "max-tick-time": "180000", "gamemode": "creative",
}
settings = {k: v for k, v in (line.split("=", 1) for line in props.splitlines() if "=" in line)
            if k in {"level-type", "generator-settings", "level-seed", "generate-structures", "difficulty",
                     "spawn-monsters", "spawn-animals", "spawn-npcs", "sync-chunk-writes"}}
settings.update(overrides)
(server / "server.properties").write_text("".join(f"{k}={v}\n" for k, v in settings.items()))
processes = {}


def launch(name, role, extra=()):
    directory = root / name
    mods = directory / "mods"
    mods.mkdir(parents=True, exist_ok=True)
    shutil.copy(sample, mods)
    if fixture.is_file():
        shutil.copy(fixture, mods)
    if role == "Client":
        (directory / "options.txt").write_text(
            'onboardAccessibility:false\npauseOnLostFocus:false\nrenderDistance:2\nsimulationDistance:5\n'
            'guiScale:2\ntutorialStep:none\nskipMultiplayerWarning:true\nnarrator:0\nsoundCategory_master:0.0\n'
            'renderClouds:"false"\njoinedFirstServer:true\nlang:en_us\nmaxFps:10\nenableVsync:false\ngraphicsMode:0\n')
    args = (args_dir / f"run{role}.args").read_text().splitlines()
    java = ["java", "-Dterminal.jline=false", "-Dterminal.ansi=false", "-Dcalamidade.traceNetwork=true",
            "-XX:ActiveProcessorCount=2", "-XX:TieredStopAtLevel=1", "-Xmx1050m" if role == "Server" else "-Xmx1250m"]
    with (root / f"{name}.txt").open("w") as log:
        processes[name] = subprocess.Popen([*java, *args, *extra], cwd=directory, stdin=subprocess.PIPE,
                                           stdout=log, stderr=subprocess.STDOUT, text=True)


def read(name):
    return (root / f"{name}.txt").read_text(errors="replace")


def wait_for(marker, count=1):
    for _ in range(180):
        for name, process in processes.items():
            if process.poll() is not None:
                raise RuntimeError(f"Unexpected exit: {name}, see {root}")
        if read("server").count(marker) >= count:
            return
        time.sleep(1)
    raise TimeoutError(marker)


def send(command, delay=2):
    print(command, flush=True)
    stream = processes["server"].stdin
    stream.write(command + "\n")
    stream.flush()
    time.sleep(delay)


def join(name, count=1):
    launch(name, "Client", ["--username", name, "--width", "480", "--height", "270",
                            "--quickPlayMultiplayer", "127.0.0.1:25589"])
    wait_for(name + " joined the game", count)
    time.sleep(6)


def close(name):
    process = processes.pop(name)
    if process.poll() is None:
        process.terminate()
        try:
            process.wait(10)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait()


def scenarios():
    launch("server", "Server")
    wait_for("Done (")
    send("list")
    join("CloudOne")
    run = "execute as CloudOne at @s run "
    send("tp CloudOne 125 5 25 0 0")
    send(run + "vfxsample beacon start")
    send(run + "vfxsample event eclipse start")
    join("CloudTwo")
    send("tp CloudTwo CloudOne", 5)
    send(run + "calamidade status")
    send(run + "vfxsample beacon release", 5)
    send(run + "vfxsample boss", 5)
    if fixture.is_file():
        send(run + "wfscene probe play", 4)
        send(run + "wfscene probe event", 4)
        send(run + "calamidade world list")
    send("calamidade boss list")
    send(run + "vfxsample receita cratera_simples", 5)
    send("calamidade terrain stats")
    send("execute in minecraft:the_nether run tp CloudTwo 0 100 0", 7)
    send(run + "vfxsample beacon start")
    send(run + "vfxsample beacon stop")
    send(run + "vfxsample event eclipse stop")
    send("kick CloudTwo")
    close("CloudTwo")
    shutil.copy(root / "CloudTwo.txt", root / "CloudTwoFirst.txt")
    join("CloudTwo", 2)
    send("tp CloudTwo CloudOne", 6)
    send(run + "calamidade bench 3 mix")
    send(run + "calamidade bench stop")
    send("calamidade status")
    send("list")



def verify():
    """Check transport invariants independently of screenshots and frame timing."""
    def require(ok, message):
        if not ok:
            raise AssertionError(message)
        print("PASS", message, flush=True)

    def packets(name):
        return re.findall(r"Play receive calamidade_awakening:(\w+) #(-?\d+)", read(name))

    server_log = read("server")
    require(server_log.count("CloudTwo joined the game") == 2 and "CloudTwo left the game" in server_log
            and "There are 2 of a max of 2 players online" in server_log, "two clients including reconnect")
    require(server_log.index("Beacon lit.") < server_log.index("CloudTwo joined the game")
            < server_log.index("Beacon released:"), "server release after late join")
    require("Eclipse started for the whole server" in server_log and "Eclipse stopped" in server_log,
            "global eclipse start and stop")
    require(server_log.index("We Need to Go Deeper") < server_log.rindex("Beacon lit.")
            < server_log.index("Beacon stopped."), "server beacon stop after Nether transition")
    require("phase=combate" in server_log and "receita_cratera_simples#0" in server_log,
            "boss phase and terrain report")
    if fixture.is_file():
        require("wfprobe:wf_scene/probe" in server_log, "WorldForge dimension event")
    if version == "0.18.0":
        print("RC server checks only. No native packet instrumentation on this version.", flush=True)
        return

    first, late, back = (packets(n) for n in ("CloudOne", "CloudTwoFirst", "CloudTwo"))
    require(server_log.count("CloudTwo joined the game") == 2 and bool(back), "reconnect with play traffic")
    require(server_log.index("Beacon lit.") < server_log.index("CloudTwo joined the game"), "late join")
    released = next(order for kind, order in first if kind == "release")
    for label, traffic in (("first", first), ("late", late)):
        stages = [kind for kind, order in traffic if order == released and kind in
                  {"event_v2", "release", "end_effect_v2"}]
        require(stages == ["event_v2", "release", "end_effect_v2"], f"{label} beacon order without duplicates")
        require({"world_event_v1", "world_end_v1", "sky_profile_v1", "boss_v1", "terrain_v1", "live_v1"}
                <= {kind for kind, _ in traffic}, f"{label} world, sky, boss, terrain and reconciliation")
        require(all(("event_v2", order) in traffic[:i] for i, (kind, order) in enumerate(traffic)
                    if kind == "terrain_v1"), f"{label} terrain follows start")
    # Beacon starts send their stage event immediately before command feedback.
    announcements = server_log.split("Beacon lit.")
    require(len(announcements) == 3 and "We Need to Go Deeper" in announcements[1], "dimension transition")
    local = re.findall(r"Play send calamidade_awakening:event_v2 #(\d+)", announcements[1])[-1]
    require(("event_v2", local) in first and ("end_effect_v2", local) in first
            and ("event_v2", local) not in late + back, "local beacon isolated and stopped")
    from collections import Counter
    sends = re.findall(r"Play send calamidade_awakening:(\w+) #(-?\d+)", server_log)
    require(Counter(sends) == Counter(first + late + back),
            f"{len(sends)} sends matched {len(first)} + {len(late)} + {len(back)} receives by channel and order ID")


if __name__ == "__main__":
    try:
        scenarios()
    finally:
        if "server" in processes and processes["server"].poll() is None:
            try:
                send("stop", 1)
                processes["server"].wait(35)
            except (BrokenPipeError, subprocess.TimeoutExpired):
                pass
        for name in list(processes):
            close(name)
    verify()
