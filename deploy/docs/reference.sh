#!/bin/sh
# make reference (ADR 278, 279): the documents' lists that come from the code, written again, in a container of the pinned
# Node image: the environment variables, the background jobs and the permissions, and the commands' words from make help
# (deploy/docs/reference.mjs); the indexes of the decision records (deploy/docs/decisions.mjs); and the links of the Spanish
# documents, led to the Spanish of what they show (deploy/docs/parity.mjs --links). With --check, as make
# lint runs it, nothing is written, and it fails when a list is not what the code gives, when a command, a topic, an event
# or a dashboard is missing from its document, or when no chain of links leads to a document. What compose.yaml's
# services are, those of every profile, Docker Compose itself says.
set -eu
cd "$(dirname "$0")/../.."

LEDGER_TEST_USER=${LEDGER_TEST_USER:-$(id -u):$(id -g)}
export LEDGER_TEST_USER

services=$(docker compose --profile '*' config --format json)
if [ "${1:-}" = --check ]; then
  printf '%s' "$services" | docker compose --profile checks run --rm -T check-documents node deploy/docs/reference.mjs --check
else
  printf '%s' "$services" | docker compose --profile checks run --rm -T --volume "$PWD/docs:/repository/docs" \
    check-documents node deploy/docs/reference.mjs
  docker compose --profile checks run --rm -T --volume "$PWD/docs:/repository/docs" \
    check-documents node deploy/docs/decisions.mjs
  # The links of the Spanish documents, led to the Spanish of what they show (deploy/docs/parity.mjs, ADR 282).
  pages=""
  for page in README.es.md SECURITY.es.md CONTRIBUTING.es.md; do
    [ -f "$page" ] && pages="$pages --volume $PWD/$page:/repository/$page"
  done
  # shellcheck disable=SC2086 # the volumes of the pages at the root are separate words on purpose
  docker compose --profile checks run --rm -T --volume "$PWD/docs:/repository/docs" $pages \
    check-documents node deploy/docs/parity.mjs --links
fi
