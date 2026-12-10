#!/bin/sh
# make spelling (ADR 300): the English of the repository in American spelling, and with one name for each thing, as
# deploy/docs/spelling.txt lists the words, over the files git tracks, in a container of the pinned Node image
# (deploy/docs/spelling.mjs). With --check, as make lint runs it, nothing is written, and it fails on each form of the list
# that a file carries.
set -eu
cd "$(dirname "$0")/../.."

LEDGER_TEST_USER=${LEDGER_TEST_USER:-$(id -u):$(id -g)}
export LEDGER_TEST_USER

if [ "${1:-}" = --check ]; then
  git ls-files -z | docker compose --profile checks run --rm -T check-documents node deploy/docs/spelling.mjs --check
else
  # The repository is mounted a second time, to be written: the container reads its files where it always does.
  git ls-files -z | docker compose --profile checks run --rm -T --volume "$PWD:/written" check-documents \
    node deploy/docs/spelling.mjs --into /written
fi
