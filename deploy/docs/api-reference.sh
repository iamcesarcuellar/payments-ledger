#!/bin/sh
# make api-reference (docs/api/reference, ADR 289): the pages of the API reference, in English and in Spanish, and the
# OpenAPI document in Spanish, written from docs/api/openapi.json, the examples of docs/api/examples and the Spanish of
# docs/es/api/translations (deploy/docs/api-reference.mjs). An English text with no Spanish yet goes into its file of
# translations, its Spanish empty, for a person to write. With --check (make lint) it writes nothing, and fails when the
# reference is not what the document and its examples give, or when something lacks its text, its example or its Spanish.
set -eu
cd "$(dirname "$0")/../.."

LEDGER_TEST_USER=${LEDGER_TEST_USER:-$(id -u):$(id -g)}
export LEDGER_TEST_USER

if [ "${1:-}" = --check ]; then
  docker compose --profile checks run --rm -T check-documents node deploy/docs/api-reference.mjs --check
else
  docker compose --profile checks run --rm -T --volume "$PWD/docs:/repository/docs" \
    check-documents node deploy/docs/api-reference.mjs
fi
