#!/bin/sh
# make openapi (ADR 142): writes docs/api/openapi.json from the document the API serves, with its members in the order
# of their names. The API runs as in the stack under test, with a database of its own, both removed at the end.
set -eu
cd "$(dirname "$0")/../.."

LEDGER_TEST_USER=${LEDGER_TEST_USER:-$(id -u):$(id -g)}
export LEDGER_TEST_USER
stack="docker compose --profile stack"
services="stack-database stack-migrate stack-api"

remove() {
  $stack rm --stop --force --volumes $services >/dev/null 2>&1 || true
}
if [ -n "$(docker compose ps --quiet --status running postgres kafka api worker simulator web 2>/dev/null)" ]; then
  echo "The development stack is running: make down first. One stack at a time." >&2
  exit 1
fi
# Removed also when the run is interrupted or stopped: the exit runs the removal.
trap remove EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
remove
docker compose build api
$stack up --detach --wait $services
# The Maven repository's folder belongs to the host's user, also when its volume or its folder was just created as root.
docker compose --profile test run --rm --no-deps --user 0:0 --entrypoint chown tests "$LEDGER_TEST_USER" /maven
$stack run --rm --no-deps stack-tests ./mvnw --batch-mode --no-transfer-progress --quiet -P tests -pl tests -am test \
  -Dsurefire.failIfNoSpecifiedTests=false -Dledger.tests.database=stack -Dledger.tests.api=http://api:8080 \
  -Dledger.tests.excluded= -Dtest=OpenApiDocumentWriter -Dledger.tests.summary=/workspace/tests/target/openapi-summary.txt
cp backend/tests/target/openapi.json docs/api/openapi.json
echo "docs/api/openapi.json written from what the API serves."
