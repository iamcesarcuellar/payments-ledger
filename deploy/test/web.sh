#!/bin/sh
# make test-web (ADR 146, 147): the panel's own tests. First its unit tests, with their coverage, in the panel's tools'
# container, which needs no stack. Then its tests in a browser: Chromium in the pinned browser image, against the stack
# under test with its demo data, created afresh and removed at the end: the critical paths, the interface's edge cases,
# and the mechanical check of every route, dialog and state at four widths, with its automatic accessibility check. Before
# them, while the demo data is as it was loaded, one scene of the captures, to see that their script runs (ADR 276).
# Then a passive scan of the same stack with ZAP (ADR 183), and a small load, to see that the load's commands run
# (deploy/load/load.sh, ADR 268). Last, the stack's logs are searched for every secret, cookie, document and account the run
# used (ADR 179).
# PLAYWRIGHT_ARGS passes arguments to Playwright (a file, --grep). It refuses to start while the development stack runs.
# make test-scan runs the scan alone (LEDGER_WEB_SCAN_ONLY=true): the stack, its demo data, the scan and the logs.
# The time of each step goes into web/test-results/summary.txt, which the CI keeps on every run, green included.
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
summary=web/test-results/summary.txt
began=$(date +%s)
stack_made=false

remove() {
  $stack rm --stop --force --volumes $services >/dev/null 2>&1 || true
  docker volume rm payments-ledger_stack-kafka-data >/dev/null 2>&1 || true
  rm -rf "$noted"
}

# Each step's heading; the time of the step that ends goes into the summary.
step_name=""
step_began=$began
step() {
  step_now=$(date +%s)
  [ -z "$step_name" ] || printf '[%s s] %s%s\n' "$((step_now - step_began))" "$step_name" "${2:-}" >> "$summary"
  step_name=$1
  step_began=$step_now
  [ -z "$1" ] || echo "== $1"
}

# At the end, whatever happened: the last step's time and the run's, then the stack under test removed, if it was made.
finish() {
  status=$?
  if [ "$status" -eq 0 ]; then
    step ""
    printf 'make test-web: passed in %s s\n' "$(($(date +%s) - began))" >> "$summary"
  else
    step "" ", where it failed"
    printf 'make test-web: failed (%s) after %s s\n' "$status" "$(($(date +%s) - began))" >> "$summary"
  fi
  [ "$stack_made" = false ] || remove
}

rm -rf web/test-results web/coverage
mkdir -p web/test-results
# Removed also when the run is interrupted or stopped: the exit runs the removal.
trap finish EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
# The machine's own speed, before anything else runs on it, and Kafka's first start below, into the summary of a run that
# brings a stack up (ADR 237).
[ "${LEDGER_WEB_UNIT_ONLY:-false}" = "true" ] || sh deploy/test/runner.sh | tee -a "$summary"
if [ "$scan_only" != "true" ]; then
  step "the panel's unit tests"
  docker compose --profile checks build --quiet web-tools
  docker compose --profile checks run --rm web-tools vitest run --coverage --configLoader runner
fi

if [ "${LEDGER_WEB_UNIT_ONLY:-false}" = "true" ]; then
  exit 0
fi

if [ -n "$(docker compose ps --quiet --status running postgres kafka api worker simulator web 2>/dev/null)" ]; then
  step "the development stack's check"
  echo "The development stack is running: make down first. One stack at a time." >&2
  exit 1
fi
stack_made=true
remove
step "the stack under test, with its demo data"
# It runs the very images this run built (ADR 188).
docker compose build api worker simulator web
sh deploy/test/same-images.sh record web/test-results/images.txt
$stack up --detach --wait $services
kafka=$($stack ps --quiet stack-kafka)
docker logs --timestamps "$kafka" 2>&1 \
  | sh deploy/test/runner.sh kafka "$(docker inspect --format '{{.State.StartedAt}}' "$kafka")" | tee -a "$summary"
sh deploy/test/same-images.sh check web/test-results/images.txt
$stack exec -T stack-database psql --quiet --username=ledger --dbname=ledger < deploy/local/demo-data.sql
$stack run --rm stack-demo

if [ "$scan_only" != "true" ]; then
  step "the browser's image"
  $stack build --quiet web-browser

  step "one scene of the captures, to see that their script runs"
  $stack run --rm --no-deps -e LEDGER_CAPTURES=/tmp/captures web-browser \
    playwright test --config captures/playwright.config.ts --grep ' dashboard$'

  step "the panel in a browser, against the stack under test"
  # shellcheck disable=SC2086
  $stack run --rm --no-deps -e LEDGER_NOTED_SECRETS="/deps/$noted" web-browser playwright test $PLAYWRIGHT_ARGS
fi

step "a passive scan of the stack under test"
# The password the scan sends with a refused sign-in is one more value no log may carry.
mkdir -p "$noted"
sed -n 's/.*"password":"\([^"]*\)".*/\1/p' deploy/test/scan.yaml > "$noted/scan.txt"
$stack run --rm --no-deps stack-scan

if [ "$scan_only" != "true" ]; then
  step "a small load, to see that the load's commands run"
  small=0
  LOAD_RUN=test-web sh deploy/load/load.sh trial || small=$?
  # What it saw, but for k6's own summary, which holds the tokens of the load's organizations.
  rm -f target/load/test-web/trial/k6.json
  mkdir -p web/test-results/load
  cp target/load/test-web/trial/* target/load/trial.txt web/test-results/load/ || true
  [ "$small" -eq 0 ] || exit "$small"
fi

step "the images, and the stack's logs"
sh deploy/test/same-images.sh check web/test-results/images.txt
mkdir -p web/test-results/logs
for service in $services; do
  $stack logs --no-color "$service" > "web/test-results/logs/$service.log" 2>&1 || true
done
sh deploy/test/logs.sh web/test-results/logs "$noted"
