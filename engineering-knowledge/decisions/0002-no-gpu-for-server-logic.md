# 0002: No GPU path for server-authoritative logic

Date: 2026-12-15. Status: accepted.

## Context

The brief asks for GPU compute "when advantageous", for singleplayer and dedicated servers, with the dedicated server
working without a GPU and without loading graphics classes, and without sending authoritative simulation to clients.

## Evidence

- Dedicated servers have no GL context; the only portable GPU route in 1.21.1 is OpenGL compute on the client's
  context ([feasibility](../gpu-compute/feasibility.md)) [doc].
- Server work in vanilla and Calamidade is branchy, writes the world and calls other mods
  ([execution audit](../minecraft-internals/execution-audit.md)) [code, doc].
- A result computed on the GPU in singleplayer but on the CPU on a server would let the two drift unless every
  float is bit-identical, which GL does not promise [doc].

## Decision

Server-authoritative results (terrain plans, guard, cues, entities) are computed on the CPU everywhere. GPU compute
is limited to client-only presentation (trail geometry, visual-only noise, particles) with a CPU fallback. Server
classes never reference GL or LWJGL classes; a check like `ArchitectureCheck` should enforce it when GPU code lands.

## Consequences

The GPU part of CCE is small and client-only. Most gains for the server come from scheduling and slicing on the CPU.
