# 0003: Measure on the reference desktop before building a scheduler

Date: 2026-12-15. Status: proposed (needs the user's go-ahead for phase B).

## Context

The brief describes an adaptive scheduler with five modes and hot switching. Phase A found only three workloads in
Calamidade that are worth moving or splitting (planner pool, guard slicing, trail meshing) and measured them only on
a 4-vCPU cloud box without the game.

## Decision

Before writing the scheduler: run `scripts/compute/run-baselines.*` and the [in-game matrix](../benchmarks/in-game-matrix.md)
on the reference desktop. Phase B then starts with the smallest piece that the numbers justify: a private
`ComputeExecutor` owning the planner pool (same behaviour, observable queue), with a VANILLA/CPU_MULTI switch, before
any GPU or ADAPTIVE mode. ADAPTIVE needs a cost model, and a cost model needs desktop data.

## Reversal

If desktop numbers show the guard or the trails cost far more than the cloud estimates, reorder the phase B list.
