#!/usr/bin/env python3
"""Turns every CCE-BENCH block under engineering-knowledge/benchmarks/raw/ into CSV tables for charts.

Reads format 1 (bare numbers); labelled values (k=v) are read too. A row whose numbers were blanked
("[REDACTED-PAN]") is kept with empty cells and redacted=1, never guessed. Run conditions that the block cannot
know (other apps open, valid or not) come from engineering-knowledge/benchmarks/runs.csv, written by hand.

Usage: python3 scripts/compute/bench_catalog.py [out_dir]   (default build/bench-catalog)
Writes steps.csv (one row per step of every run), summary.csv (the VANILLA against CPU_MULTI lines) and clientwork.csv
(the #cw lines: client render-thread time per step for light updates, section compiles, uploads and packets).
steps.csv marks paused=1 where the whole game was paused from outside: a #paused line names the step, or, for blocks
older than that line, the row meets the rule of BenchReport.outsidePause as far as a compact row shows it (worst tick
and worst frame at least 1000 ms and within 20 % of each other, GC under 500 ms, marker tick, guard and the step's
whole commit under 200 ms; the client work of #cw lines is not checked). Charts should leave paused rows out.
Standard library only.
"""
import csv
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
RAW = ROOT / "engineering-knowledge" / "benchmarks" / "raw"
RUNS = ROOT / "engineering-knowledge" / "benchmarks" / "runs.csv"

STEP_COLS = ["run", "step", "mode", "round", "redacted",
             "ticks", "tick_avg", "tick_p50", "tick_p95", "tick_p99", "tick_max",
             "fps_avg", "fps_low1", "frame_p99", "frame_max", "gc_ms",
             "runs_ok", "runs_refused", "wait_max", "mtick_max", "guard_max", "commit_sum_ms", "commit_ticks_max",
             "plans", "paused", "note"]
CLIENT_PROBES = ["light", "lightpoll", "compile", "upload", "packets"]
CLIENT_COLS = ["run", "step", "mode", "round"] + [f"{p}_{k}" for p in CLIENT_PROBES for k in ("sum_ms", "frame_max_ms", "calls")]
SUMMARY_COLS = ["run", "step", "max_v", "max_c", "p99_v", "p99_c", "mtick_v", "mtick_c", "low1_v", "low1_c"]


def numbers(text):
    """Values of a column group, labelled (k=v) or bare; '-' gives empty cells."""
    out = []
    for token in text.split():
        value = token.split("=", 1)[1] if "=" in token else token
        out.append("" if value == "-" else value)
    return out


def parse_row(run, line):
    parts = [p.strip() for p in line.split("|")]
    head = parts[0].split()
    row = dict.fromkeys(STEP_COLS, "")
    row.update(run=run, step=head[0], mode=head[1], round=head[2])
    rest = parts[1:]
    if rest and rest[0] == "[REDACTED-PAN]":
        row["redacted"] = "1"
    else:
        row["redacted"] = "0"
        ticks = numbers(rest[0])
        for key, value in zip(["ticks", "tick_avg", "tick_p50", "tick_p95", "tick_p99", "tick_max"], ticks):
            row[key] = value
    if len(rest) > 1:
        for key, value in zip(["fps_avg", "fps_low1", "frame_p99", "frame_max"], numbers(rest[1])):
            row[key] = value
    if len(rest) > 2:
        row["gc_ms"] = rest[2]
    if len(rest) > 3:
        for key, value in zip(["runs_ok", "runs_refused"], numbers(rest[3])):
            row[key] = value
    if len(rest) > 4:
        for key, value in zip(["wait_max", "mtick_max", "guard_max", "commit_sum_ms", "commit_ticks_max"], numbers(rest[4])):
            row[key] = value
    if len(rest) > 5:
        row["plans"] = rest[5]
    if len(rest) > 6:
        row["note"] = " | ".join(rest[6:])
    return row


PAIR = re.compile(r"V ([\d.]+) C ([\d.]+)")


def parse_summary(run, line):
    parts = [p.strip() for p in line[1:].split("|")]
    row = dict.fromkeys(SUMMARY_COLS, "")
    row.update(run=run, step=parts[0])
    for part in parts[1:]:
        key, _, rest = part.partition(" ")
        m = PAIR.search(rest)
        if m and key in ("max", "p99", "mtick", "low1"):
            row[key + "_v"], row[key + "_c"] = m.group(1), m.group(2)
    return row


PAUSE_MS = 1000.0


def num(value):
    try:
        return float(value)
    except ValueError:
        return 0.0


def looks_paused(row):
    """Same rule as BenchReport.outsidePause, from the compact row alone."""
    if row["redacted"] == "1" or not row["frame_max"]:
        return False
    tick, frame = num(row["tick_max"]), num(row["frame_max"])
    if tick < PAUSE_MS or frame < PAUSE_MS or min(tick, frame) < 0.8 * max(tick, frame) or num(row["gc_ms"]) >= PAUSE_MS / 2:
        return False
    return max(num(row["mtick_max"]), num(row["guard_max"]), num(row["commit_sum_ms"])) < PAUSE_MS / 5


PAUSED = re.compile(r"#paused (\S+) (\S+) (\S+):")


def main():
    out = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "build" / "bench-catalog"
    out.mkdir(parents=True, exist_ok=True)
    steps, summary, client = [], [], []
    for path in sorted(RAW.glob("*.txt")):
        run = path.stem
        inside = False
        flagged = set()
        first = len(steps)
        for line in path.read_text(encoding="utf-8").splitlines():
            line = line.strip().replace("&gt;", ">")
            if line.startswith("=== CCE-BENCH") and line.endswith("BEGIN ==="):
                inside = True
                continue
            if line.startswith("=== CCE-BENCH") and line.endswith("END ==="):
                inside = False
                continue
            if inside and line.startswith("#cw ") and not line.startswith("#cw probes"):
                parts = [p.strip() for p in line[4:].split("|")]
                head = parts[0].split()
                row = dict(run=run, step=head[0], mode=head[1], round=head[2])
                for probe, part in zip(CLIENT_PROBES, parts[1:]):
                    for key, value in zip(("sum_ms", "frame_max_ms", "calls"), part.split()):
                        row[f"{probe}_{key}"] = value
                client.append(row)
            m = PAUSED.match(line)
            if inside and m:
                flagged.add(m.groups())
            if not inside or not line or line.startswith("#"):
                continue
            if line.startswith("="):
                summary.append(parse_summary(run, line))
            elif "|" in line:
                steps.append(parse_row(run, line))
        for row in steps[first:]:
            row["paused"] = "1" if (row["step"], row["mode"], row["round"]) in flagged or looks_paused(row) else "0"
    for name, cols, rows in (("steps.csv", STEP_COLS, steps), ("summary.csv", SUMMARY_COLS, summary),
                             ("clientwork.csv", CLIENT_COLS, client)):
        with open(out / name, "w", newline="", encoding="utf-8") as f:
            w = csv.DictWriter(f, fieldnames=cols, restval="")
            w.writeheader()
            w.writerows(rows)
    known = set()
    if RUNS.exists():
        with open(RUNS, encoding="utf-8") as f:
            known = {r["run"] for r in csv.DictReader(f)}
    missing = sorted({r["run"] for r in steps} - known)
    print(f"{len(steps)} steps, {len(summary)} summary lines, {len(client)} client work lines, {len({r['run'] for r in steps})} runs -> {out}")
    if missing:
        print("runs without a line in runs.csv: " + ", ".join(missing))


if __name__ == "__main__":
    main()
