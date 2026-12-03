#!/bin/sh
# make test-web (ADR 146, 147): the panel's own tests. First its unit tests, with their coverage, in the panel's tools'
# container, which needs no stack. Then its tests in a browser: Chromium in the pinned browser image, against the stack
# under test with its demo data, created afresh and removed at the end: the critical paths, the interface's edge cases,
# and the mechanical check of every route, dialog and state at four widths, with its automatic accessibility check.
# Then a passive scan of the same stack with ZAP (ADR 183). Last, the stack's logs are searched for every secret,
# cookie, document and account the run used (ADR 179).
# PLAYWRIGHT_ARGS passes arguments to Playwright (a file, --grep). It refuses to start while the development stack runs.
# make test-scan runs the scan alone (LEDGER_WEB_SCAN_ONLY=true): the stack, its demo data, the scan and the logs.
set -eu
cd "$(dirname "$0")/../.."

LEDGER_TEST_USER=${LEDGER_TEST_USER:-$(id -u):$(id -g)}
export LEDGER_TEST_USER
stack="docker compose --profile stack"
services="stack-database stack-kafka stack-migrate stack-simulator-migrate stack-simulator stack-api stack-api-2 stack-worker stack-worker-webhooks stack-worker-reconciliation stack-web"
PLAYWRIGHT_ARGS=${PLAYWRIGHT_ARGS:-}
scan_only=${LEDGER_WEB_SCAN_ONLY:-false}
# What the browser's tests and the scan note for the check of the logs; never kept with the run's results.
noted=web/test-results/secrets

remove() {
  $stack rm --stop --force --volumes $services >/dev/null 2>&1 || true
  docker volume rm payments-ledger_stack-kafka-data >/dev/null 2>&1 || true
  rm -rf "$noted"
}

rm -rf web/test-results web/coverage
if [ "$scan_only" != "true" ]; then
  docker compose --profile checks build --quiet web-tools
  echo "== the panel's unit tests"
  docker compose --profile checks run --rm web-tools vitest run --coverage --configLoader runner
fi

if [ "${LEDGER_WEB_UNIT_ONLY:-false}" = "true" ]; then
  exit 0
fi

if [ -n "$(docker compose ps --quiet --status running postgres kafka api worker simulator web 2>/dev/null)" ]; then
  echo "The development stack is running: make down first. One stack at a time." >&2
  exit 1
fi
# Removed also when the run is interrupted or stopped: the exit runs the removal.
trap remove EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
remove
echo "== the stack under test, with its demo data"
# It runs the very images this run built (ADR 188).
mkdir -p web/test-results
docker compose build api worker simulator web
sh deploy/test/same-images.sh record web/test-results/images.txt
$stack up --detach --wait $services
sh deploy/test/same-images.sh check web/test-results/images.txt
$stack exec -T stack-database psql --quiet --username=ledger --dbname=ledger < deploy/local/demo-data.sql
$stack run --rm stack-demo

if [ "$scan_only" != "true" ]; then
  echo "== the panel in a browser, against the stack under test"
  $stack build --quiet web-browser
  # shellcheck disable=SC2086
  $stack run --rm --no-deps -e LEDGER_NOTED_SECRETS="/deps/$noted" web-browser playwright test $PLAYWRIGHT_ARGS
fi

echo "== a passive scan of the stack under test"
# The password the scan sends with a refused sign-in is one more value no log may carry.
mkdir -p "$noted"
sed -n 's/.*"password":"\([^"]*\)".*/\1/p' deploy/test/scan.yaml > "$noted/scan.txt"
$stack run --rm --no-deps stack-scan

echo "== the images, and the stack's logs"
sh deploy/test/same-images.sh check web/test-results/images.txt
mkdir -p web/test-results/logs
for service in $services; do
  $stack logs --no-color "$service" > "web/test-results/logs/$service.log" 2>&1 || true
done
sh deploy/test/logs.sh web/test-results/logs "$noted"
