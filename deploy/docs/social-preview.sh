#!/bin/sh
# make social-preview (ADR 304): the social preview, docs/social-preview.png, drawn again (deploy/docs/social-preview.mjs) in a
# container of the pinned Node image, with no network. With --check, as make lint runs it, nothing is written, and it fails
# when the picture kept is not the one drawn, or when what it says is not on the front page.
set -eu
cd "$(dirname "$0")/../.."

LEDGER_TEST_USER=${LEDGER_TEST_USER:-$(id -u):$(id -g)}
export LEDGER_TEST_USER

if [ "${1:-}" = --check ]; then
  docker compose --profile checks run --rm -T check-documents node deploy/docs/social-preview.mjs --check
else
  docker compose --profile checks run --rm -T --volume "$PWD/docs:/repository/docs" check-documents \
    node deploy/docs/social-preview.mjs
fi
