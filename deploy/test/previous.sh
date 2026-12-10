#!/bin/sh
# make test-previous (ADR 227): the previous version's own tests against this version's schema. A change of version
# migrates the database before the new version starts, and the previous one keeps serving on it until the switch, and
# again if the change is rolled back (ADR 228): every migration must leave a schema the previous version still works
# on (expand first; contract in a later version). PREVIOUS=<commit> names the previous version: the CI gives origin/main
# on a branch, and on main the commit main was at before the push. When no migration changed between that version and
# this working tree, the previous version already runs on this schema and nothing runs. Otherwise a test database is
# created, this version's migration jobs bring it to this schema (ThisVersionSchemaTest), and the previous version's
# smoke tests run on it with its own code: its answers of the API for every operation that moves money, the chart,
# holds, pricing, payments, payouts, webhooks, reconciliation, tokens and reports. Its migrations find a history that
# is ahead of them, and leave it as it is (Flyway's future migrations).
set -eu
cd "$(dirname "$0")/../.."

base=${PREVIOUS:-origin/main}
out=target/previous
LEDGER_TEST_USER=${LEDGER_TEST_USER:-$(id -u):$(id -g)}
export LEDGER_TEST_USER
# The previous version's smoke tests: classes every version since the backend's edge cases has (ADR 227). A class a
# later version renames is still found in the previous one under its old name until the rename reaches main.
SMOKE=ChartAndEntryAnswersTest,HoldAndPricingAnswersTest,PaymentAndPayoutAnswersTest,WebhookAndReconciliationAnswersTest,TokenReportAndTrailAnswersTest
MIGRATIONS="backend/**/src/main/resources/db/** backend/**/migrations/**"

if ! git rev-parse --verify --quiet "$base^{commit}" >/dev/null; then
  echo "The previous version $base is not a commit of this repository: fetch it first." >&2
  exit 1
fi
short=$(git rev-parse --short "$base^{commit}")
set -f
paths=""
for path in $MIGRATIONS; do paths="$paths :(glob)$path"; done
# shellcheck disable=SC2086 # the migrations' paths are separate words on purpose
changed=$( { git diff --name-only "$base" -- $paths; git ls-files --others --exclude-standard -- $paths; } | sort -u)
set +f
if [ -z "$changed" ]; then
  echo "previous version $short: no migration changed since, so it already runs on this schema: nothing to check"
  exit 0
fi
echo "previous version $short against this schema, which these files change:"
echo "$changed" | sed 's/^/  /'

rm -rf "$out"
mkdir -p "$out"
git archive "$base" backend | tar -x -C "$out"
started=$(date +%s)
# What the check had reached: its verdict on the schema is given only once the previous version's tests ran.
phase=setup
finish() {
  status=$?
  docker compose --profile test rm --stop --force --volumes test-database >/dev/null 2>&1 || true
  if [ "$status" -eq 0 ]; then
    echo "make test-previous: the previous version $short passed its smoke tests on this schema in $(($(date +%s) - started)) s"
  elif [ "$phase" = previous ]; then
    echo "make test-previous: the previous version $short does not work on this schema (see above): a migration of this" \
      "version must leave the previous one working (expand first, contract in a later version, ADR 227)" >&2
  elif [ "$phase" = this-schema ]; then
    echo "make test-previous: this version's migrations failed on an empty test database (see above): the previous" \
      "version $short was not run" >&2
  else
    echo "make test-previous: the check could not run (see above): the previous version $short was not run" >&2
  fi
  exit "$status"
}
trap finish EXIT

# The Maven repository's folder belongs to the host's user, also when its volume or its folder was just created as root.
docker compose --profile test run --rm --no-deps --user 0:0 --entrypoint chown tests "$LEDGER_TEST_USER" /maven
docker compose --profile test up --detach --wait --force-recreate test-database >/dev/null 2>&1 \
  || { echo "The test database did not start." >&2; exit 1; }
phase=this-schema
maven="./mvnw --batch-mode --no-transfer-progress --quiet -P tests -pl tests -am test \
  -Dsurefire.failIfNoSpecifiedTests=false -Dledger.tests.database=required -Dledger.tests.complete=false"
# shellcheck disable=SC2086 # Maven and its options are separate words on purpose
docker compose --profile test run --rm --no-deps tests $maven -Dledger.tests.excluded= -Dgroups=previous \
  -Dledger.tests.summary=/workspace/tests/target/previous/this-schema.txt \
  || { cat backend/tests/target/previous/this-schema.txt 2>/dev/null || true; echo "This version's migrations failed." >&2; exit 1; }
this_ran=$(sed -n 's/^  tests: \([0-9]*\) run.*/\1/p' backend/tests/target/previous/this-schema.txt 2>/dev/null || true)
if [ "${this_ran:-0}" -eq 0 ]; then
  echo "No test brought the test database to this version's schema (ThisVersionSchemaTest did not run)." >&2
  exit 1
fi
echo "  this version's migrations applied"
phase=previous
# The previous version's own code and tests, with its own Maven wrapper and settings, on the same test database.
status=0
# shellcheck disable=SC2086 # Maven and its options are separate words on purpose
docker compose --profile test run --rm --no-deps --volume "$PWD/$out/backend:/previous" --workdir /previous tests \
  $maven -Dtest="$SMOKE" -Dledger.tests.summary=/previous/tests/target/previous-summary.txt || status=$?
cat "$out/backend/tests/target/previous-summary.txt" 2>/dev/null || echo "No summary: the previous version's run stopped before its tests."
ran=$(sed -n 's/^  tests: \([0-9]*\) run.*/\1/p' "$out/backend/tests/target/previous-summary.txt" 2>/dev/null || true)
if [ "$status" -eq 0 ] && [ "${ran:-0}" -eq 0 ]; then
  echo "None of the smoke tests ($SMOKE) exists in the previous version." >&2
  status=1
fi
exit "$status"
