#!/usr/bin/env sh
# Calamidade Compute Engine, phase A: runs the pure-Java baseline and the GPU probe three times each.
# Every run keeps its own output folder under build/compute-baseline/ and build/compute-gpu-probe/, so run-to-run
# noise stays visible. See engineering-knowledge/benchmarks/phase-a-baselines.md.
set -e
cd "$(dirname "$0")/../.."
for i in 1 2 3; do
  ./gradlew --no-daemon computeBaseline
done
for i in 1 2 3; do
  ./gradlew --no-daemon computeGpuProbe || echo "GPU probe run $i failed; see the log above"
done
echo "Done. Send build/compute-baseline and build/compute-gpu-probe."
