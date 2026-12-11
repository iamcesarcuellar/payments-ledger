#!/bin/sh
# make test-contracts (ADR 142): what this branch publishes against what the base publishes (main by default;
# CONTRACTS_BASE=<commit> names another). The OpenAPI document is compared by oasdiff, which fails on an incompatible
# change that docs/api/declared-changes.md does not declare; the events' schemas, by the tests' own check, which accepts
# in a version the base has only new optional fields, or a change under a path that docs/events/declared-changes.txt
# declares. Nothing published to compare against is said, not failed. A run that stops before its tests (Maven not
# fetched, the code not compiled), or that ends without running any, compared nothing, and fails saying so: only a
# failed test of the schemas is an incompatible change. deploy/test/contracts-verdicts.sh checks these verdicts first.
set -eu
cd "$(dirname "$0")/../.."

base=${CONTRACTS_BASE:-main}
out=backend/tests/target/contracts
LEDGER_TEST_USER=${LEDGER_TEST_USER:-$(id -u):$(id -g)}
export LEDGER_TEST_USER

if ! git rev-parse --verify --quiet "$base^{commit}" >/dev/null; then
  echo "The base $base is not a commit of this repository: fetch it first." >&2
  exit 1
fi
rm -rf "$out"
mkdir -p "$out/base"
echo "contracts against $base ($(git rev-parse --short "$base^{commit}"))"

if git cat-file -e "$base:docs/api/openapi.json" 2>/dev/null; then
  git show "$base:docs/api/openapi.json" > "$out/base/openapi.json"
  # What ADR 142 counts as incompatible: oasdiff's errors and warnings (a response a client must handle differently),
  # and an optional field removed from a response, which a client that reads it would notice, although oasdiff calls it
  # information: deploy/test/oasdiff-levels.txt raises that rule to an error.
  docker compose --profile checks run --rm check-oasdiff breaking "$out/base/openapi.json" docs/api/openapi.json \
    --severity-levels deploy/test/oasdiff-levels.txt --fail-on WARN \
    --err-ignore docs/api/declared-changes.md --warn-ignore docs/api/declared-changes.md
  echo "  api: no incompatible change of the OpenAPI document that is not declared"
else
  echo "  api: $base publishes no OpenAPI document yet: nothing to compare against"
fi

if git cat-file -e "$base:docs/events/schemas" 2>/dev/null; then
  git archive "$base" docs/events/schemas | tar -x -C "$out/base"
fi
status=0
# The Maven repository's folder belongs to the host's user, also when its volume or its folder was just created as root.
docker compose --profile test run --rm --no-deps --user 0:0 --entrypoint chown tests "$LEDGER_TEST_USER" /maven
docker compose --profile test run --rm --no-deps tests ./mvnw --batch-mode --no-transfer-progress --quiet -P tests -pl tests \
  -am test -Dsurefire.failIfNoSpecifiedTests=false -Dledger.tests.database=none -Dledger.tests.excluded= \
  -Dgroups=contracts -Dledger.tests.contracts.base=/workspace/tests/target/contracts/base/docs/events/schemas \
  -Dledger.tests.summary=/workspace/tests/target/contracts/summary.txt || status=$?
cat "$out/summary.txt" 2>/dev/null || true
failed=$(sed -n 's/^  tests: [0-9]* run, [0-9]* passed, \([0-9]*\) failed,.*/\1/p' "$out/summary.txt" 2>/dev/null || true)
if [ "$status" -ne 0 ]; then
  if [ ! -f "$out/summary.txt" ]; then
    echo "  events: the run stopped before its tests, so nothing was compared (see above)" >&2
  elif [ "${failed:-0}" -gt 0 ]; then
    echo "  events: an incompatible change of a published version (see above)" >&2
  else
    echo "  events: the run failed, though no test of the schemas did (see above)" >&2
  fi
  exit "$status"
fi
ran=$(sed -n 's/^  tests: \([0-9]*\) run.*/\1/p' "$out/summary.txt" 2>/dev/null || true)
if [ "${ran:-0}" -eq 0 ]; then
  echo "  events: no test of the schemas ran, so nothing was compared" >&2
  exit 1
fi
if grep -q ' 1 aborted' "$out/summary.txt"; then
  echo "  events: $base publishes no schemas yet: nothing to compare against"
else
  echo "  events: every version $base publishes changed only compatibly, or as declared"
fi
