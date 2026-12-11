#!/bin/sh
# make version (ADR 301): the product's version written in every place that carries it, in a container of the pinned Node
# image (deploy/docs/version.mjs); the API's document, which the API writes from its build, comes after it (the Makefile
# runs make openapi and make api-reference). With --check, as make lint runs it, nothing is written, and it fails on each
# place that carries another version than the backend's; with --check <version>, as the release runs it, also when the
# backend's is not that one.
set -eu
cd "$(dirname "$0")/../.."

LEDGER_TEST_USER=${LEDGER_TEST_USER:-$(id -u):$(id -g)}
export LEDGER_TEST_USER

if [ "${1:-}" = --check ]; then
  docker compose --profile checks run --rm -T check-documents node deploy/docs/version.mjs --check ${2:+"$2"}
else
  # The repository is mounted a second time, to be written: the container reads its files where it always does.
  docker compose --profile checks run --rm -T --volume "$PWD:/written" check-documents \
    node deploy/docs/version.mjs "${1:?which version? version.sh <major.minor.patch>}" --into /written
fi
