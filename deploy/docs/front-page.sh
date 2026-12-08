#!/bin/sh
# What the front page may say (deploy/docs/front-page.mjs, ADR 272), in a container of the pinned Node image: make lint runs it.
# What compose.yaml's services are, those of every profile, Docker Compose itself says.
set -eu
cd "$(dirname "$0")/../.."

services=$(docker compose --profile '*' config --format json)
printf '%s' "$services" | docker compose --profile checks run --rm -T check-documents node deploy/docs/front-page.mjs
