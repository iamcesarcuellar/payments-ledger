# 47. The panel reaches the simulator through its own origin and draws QR codes itself

[Español](../es/adr/0047-panel-and-simulator.md)

- Status: accepted; amended by [ADR 190](0190-the-charts-shape-and-what-it-leaves-outside.md) and [ADR 247](0247-the-way-in-is-a-network-load-balancer.md)
- Date: 2026-11-26

## Context

The panel gets two features that are not the ledger's API: a Simulator section that drives the simulated rail
(sending payments from its external participant, switching faults, watching transfers), and the image of a
wallet's QR codes, whose content the ledger hands out.

## Considered options

1. Call the simulator on its own port from the browser, with CORS.
2. Forward `/simulator/api` through the panel's web server, as `/api` already is.
3. Proxy the simulator through the ledger's API.

For the image: render it on the server, or draw it in the browser with a small library.

## Decision

Option 2: nginx forwards `/simulator/api/` to the simulator's `/api/` (never its participants' `/rail` endpoints),
so the panel stays on one origin and the ledger's API knows nothing of the simulator's tools. The section is marked
as a simulated rail with synthetic data, for local use only. QR images are drawn in the browser with `uqr` (MIT, no
dependencies) as one SVG path; the ledger returns only the content.

## Consequences

- No CORS, no second origin, and the simulator's API stays off the ledger's.
- Whoever reaches the panel reaches the simulator's unauthenticated API: acceptable for a local tool only.
- One small dependency in the panel, pinned exactly like the others.
