#!/bin/sh
# make examples (docs/api/examples, ADR 288): an example of each operation of the API, recorded against the stack under
# test with the demo data in English (deploy/docs/examples.mjs), into docs/api/examples, one file for each resource of the
# reference. The stack is created here and removed at the end, its volumes with it; the development stack must be down,
# since one stack runs at a time. The worker seals and evaluates the invariants only once an hour while it records
# (deploy/docs/examples.env). The system's health is recorded first, on the quiet stack, before the demo data, when no
# event has spread over the partitions yet; then the rest. Identifiers, instants and secrets are replaced by fixed ones,
# so that two recordings write the same files; the answers as they came are kept in target/examples-raw, to compare two
# recordings. The CI does not record: make lint checks that the examples kept still match the document.
set -eu
cd "$(dirname "$0")/../.."

LEDGER_TEST_USER=${LEDGER_TEST_USER:-$(id -u):$(id -g)}
LEDGER_STACK_SETTINGS=deploy/docs/examples.env
export LEDGER_TEST_USER LEDGER_STACK_SETTINGS
stack="docker compose --profile stack"
services="stack-database stack-kafka stack-migrate stack-simulator-migrate stack-simulator stack-api stack-api-2 stack-worker stack-worker-webhooks stack-worker-reconciliation stack-web"
began=$(date +%s)

remove() {
  # shellcheck disable=SC2086 # the services are separate words on purpose
  $stack rm --stop --force --volumes $services >/dev/null 2>&1 || true
  docker volume rm payments-ledger_stack-kafka-data >/dev/null 2>&1 || true
}

if [ -n "$(docker compose ps --quiet --status running postgres kafka api worker simulator web 2>/dev/null)" ]; then
  echo "The development stack is running: make down first. One stack at a time." >&2
  exit 1
fi

trap remove EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
docker compose build --quiet api worker simulator web
remove
echo "== the stack under test"
# shellcheck disable=SC2086 # the services are separate words on purpose
$stack up --detach --wait --quiet-pull $services

record() {
  $stack run --rm --no-deps -e LEDGER_EXAMPLES_PHASE="$1" -e LEDGER_EXAMPLES_BEGAN="${2:-}" -e LEDGER_EXAMPLES_RAW=/raw \
    --volume "$PWD/deploy/docs/examples.mjs:/demo/examples.mjs:ro" --volume "$PWD/docs/api/openapi.json:/demo/openapi.json:ro" \
    --volume "$PWD/docs/api/examples:/examples" --volume "$PWD/target/examples-raw:/raw" \
    stack-demo node /demo/examples.mjs
}

echo "== the quiet stack"
mkdir -p docs/api/examples target/examples-raw
record quiet

echo "== the demo data"
loaded=$(date +%s%3N)
$stack exec -T stack-database psql --quiet --username=ledger --dbname=ledger < deploy/local/demo-data.sql
$stack run --rm -e LEDGER_DEMO_LANGUAGE=en stack-demo

echo "== the examples"
record examples "$loaded"
echo "Recorded in $(($(date +%s) - began)) seconds."
