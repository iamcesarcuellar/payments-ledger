#!/bin/sh
# The two languages kept together (deploy/docs/parity.mjs, ADR 282), in a container of the pinned Node image: make lint runs it.
# With --stamp <document>..., as make fingerprint runs it, it writes in each Spanish document the fingerprint of its English as
# it is now, once a change of the English is carried into it.
set -eu
cd "$(dirname "$0")/../.."

LEDGER_TEST_USER=${LEDGER_TEST_USER:-$(id -u):$(id -g)}
export LEDGER_TEST_USER

if [ "${1:-}" = --stamp ]; then
  shift
  [ "$#" -gt 0 ] || { echo "Which documents? make fingerprint DOCUMENTS=docs/es/<document>" >&2; exit 1; }
  set -- --stamp "$@"
  root=""
  for page in README.es.md SECURITY.es.md CONTRIBUTING.es.md; do
    [ -f "$page" ] && root="$root --volume $PWD/$page:/repository/$page"
  done
  # shellcheck disable=SC2086 # the volumes of the pages at the root are separate words on purpose
  docker compose --profile checks run --rm -T --volume "$PWD/docs:/repository/docs" $root \
    check-documents node deploy/docs/parity.mjs "$@"
else
  docker compose --profile checks run --rm -T check-documents node deploy/docs/parity.mjs
fi
