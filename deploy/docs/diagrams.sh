#!/bin/sh
# make diagrams (ADR 273): the documents' diagrams that come from the code, written again (deploy/docs/diagrams.mjs), in a
# container of the pinned Node image. With --check, as make lint runs it, nothing is written, and it fails when a diagram is not
# what the code gives. What compose.yaml's services are, Docker Compose itself says.
set -eu
cd "$(dirname "$0")/../.."

LEDGER_TEST_USER=${LEDGER_TEST_USER:-$(id -u):$(id -g)}
export LEDGER_TEST_USER

services=$(docker compose config --format json)
if [ "${1:-}" = --check ]; then
  printf '%s' "$services" | docker compose --profile checks run --rm -T check-documents node deploy/docs/diagrams.mjs --check
else
  # The front page in each language that has it (ADR 282).
  pages=""
  for page in README.md README.es.md; do
    [ -f "$page" ] && pages="$pages --volume $PWD/$page:/repository/$page"
  done
  # shellcheck disable=SC2086 # the volumes of the front pages are separate words on purpose
  printf '%s' "$services" | docker compose --profile checks run --rm -T --volume "$PWD/docs:/repository/docs" $pages \
    check-documents node deploy/docs/diagrams.mjs
fi
