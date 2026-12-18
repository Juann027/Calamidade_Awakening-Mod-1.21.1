#!/usr/bin/env python3
"""Turns every CCE-BENCH block under engineering-knowledge/benchmarks/raw/ into CSV tables for charts.

Reads format 1 (bare numbers); labelled values (k=v) are read too. A row whose numbers were blanked
("[REDACTED-PAN]") is kept with empty cells and redacted=1, never guessed. Run conditions that the block cannot
know (other apps open, valid or not) come from engineering-knowledge/benchmarks/runs.csv, written by hand.

Usage: python3 scripts/compute/bench_catalog.py [out_dir]   (default build/bench-catalog)
Writes steps.csv (one row per step of every run) and summary.csv (the VANILLA against CPU_MULTI lines).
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
             "plans", "note"]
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


def main():
    out = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "build" / "bench-catalog"
    out.mkdir(parents=True, exist_ok=True)
    steps, summary = [], []
    for path in sorted(RAW.glob("*.txt")):
        run = path.stem
        inside = False
        for line in path.read_text(encoding="utf-8").splitlines():
            line = line.strip().replace("&gt;", ">")
            if line.startswith("=== CCE-BENCH") and line.endswith("BEGIN ==="):
                inside = True
                continue
            if line.startswith("=== CCE-BENCH") and line.endswith("END ==="):
                inside = False
                continue
            if not inside or not line or line.startswith("#"):
                continue
            if line.startswith("="):
                summary.append(parse_summary(run, line))
            elif "|" in line:
                steps.append(parse_row(run, line))
    for name, cols, rows in (("steps.csv", STEP_COLS, steps), ("summary.csv", SUMMARY_COLS, summary)):
        with open(out / name, "w", newline="", encoding="utf-8") as f:
            w = csv.DictWriter(f, fieldnames=cols)
            w.writeheader()
            w.writerows(rows)
    known = set()
    if RUNS.exists():
        with open(RUNS, encoding="utf-8") as f:
            known = {r["run"] for r in csv.DictReader(f)}
    missing = sorted({r["run"] for r in steps} - known)
    print(f"{len(steps)} steps, {len(summary)} summary lines, {len({r['run'] for r in steps})} runs -> {out}")
    if missing:
        print("runs without a line in runs.csv: " + ", ".join(missing))


if __name__ == "__main__":
    main()
