# 20. Demo data loaded by a dependency-free script in a one-off container

[Español](../es/adr/0020-demo-data-loader-in-a-container.md)

- Status: accepted; supersedes [ADR 17](0017-demo-data-through-the-api.md)
- Date: 2026-11-26

## Context

ADR 17 created the demo organizations, members and wallets through the API with a shell script that
needed `curl` and `jq` on the machine of whoever ran `make demo`. Someone who clones the repository
should need Docker and `make`, nothing else. The demo now also records journal entries, which must not
be duplicated when `make demo` runs again.

## Considered options

1. Keep the shell script and document `curl` and `jq` as requirements.
2. A loader image of its own, built from a new Dockerfile.
3. A plain Node script with no packages, run by a one-off service on the Node image already pinned in
   `compose.yaml`.

## Decision

Option 3. `deploy/local/demo-data.mjs` uses only what Node ships (`fetch`, a small cookie jar). The
`demo` service sits behind the `demo` profile, publishes no port, has a memory limit and no restart
policy, mounts the script read-only and runs as the image's unprivileged user; `make demo` runs it with
`docker compose run --rm` after loading the people by SQL, as before. It signs in as the demo owner and
works through the panel's address inside the compose network, as a browser does.

Every step stays safe to repeat: organizations are found by name, existing members and wallets answer
409, and each demo entry carries a fixed idempotency key and is skipped when an entry with its
description exists already (keys are honoured for a day; descriptions last).

## Consequences

- `make demo` needs Docker and `make` only, and no image is built for it.
- The loader follows every API rule, idempotency included, like any other client.
- Repeating `make demo` within a day replays nothing at all: the descriptions are found first.
