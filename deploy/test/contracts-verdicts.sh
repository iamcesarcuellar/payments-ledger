#!/bin/sh
# make test-contracts checks its own verdicts first (ADR 142), each against a stand-in for Docker whose containers succeed
# at once and whose tests' Maven does what the case says: a run that stops before its tests (Maven not fetched, the code
# not compiled), or that ends without running any, compared nothing, and says so; a failed test of the schemas is an
# incompatible change; a run whose tests pass changed only compatibly. It needs no Docker and no network.
set -eu
cd "$(dirname "$0")/../.."

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cat > "$work/docker" <<'STAND_IN'
#!/bin/sh
# The stand-in for Docker: every container succeeds, but the tests' Maven does what CONTRACTS_CASE says, and writes the
# run's summary where the tests' container would.
case "$*" in
  *mvnw*) ;;
  *) exit 0 ;;
esac
summary=backend/tests/target/contracts/summary.txt
case "$CONTRACTS_CASE" in
  stopped)
    echo "wget: Failed to fetch the Maven distribution (the stand-in)" >&2
    exit 1 ;;
  none)
    exit 0 ;;
  incompatible)
    printf '%s\n' 'payments-ledger tests: the stand-in' \
      '  tests: 1 run, 0 passed, 1 failed, 0 aborted, 0 skipped (contracts 1)' > "$summary"
    exit 1 ;;
  compatible)
    printf '%s\n' 'payments-ledger tests: the stand-in' \
      '  tests: 1 run, 1 passed, 0 failed, 0 aborted, 0 skipped (contracts 1)' > "$summary"
    exit 0 ;;
esac
echo "The stand-in has no case $CONTRACTS_CASE." >&2
exit 2
STAND_IN
chmod +x "$work/docker"

# Runs make test-contracts' script on one case: it must end with the status given, say the verdict given, and not say
# the other.
verdict() {
  status=0
  CONTRACTS_CASE=$1 CONTRACTS_BASE=HEAD PATH="$work:$PATH" sh deploy/test/contracts.sh > "$work/said" 2>&1 || status=$?
  if [ "$status" -ne "$2" ] || ! grep -q -F -- "$3" "$work/said" || grep -q -F -- "$4" "$work/said"; then
    echo "make test-contracts, when $5, should end with status $2 and say \"$3\", not \"$4\"; it ended with $status and said:" >&2
    sed 's/^/    /' "$work/said" >&2
    exit 1
  fi
}
verdict stopped 1 "events: the run stopped before its tests, so nothing was compared" \
  "events: an incompatible change" "its Maven stops before the tests"
verdict none 1 "events: no test of the schemas ran, so nothing was compared" \
  "changed only compatibly" "its Maven ends with no test run"
verdict incompatible 1 "events: an incompatible change of a published version" \
  "events: the run stopped before its tests" "a test of the schemas fails"
verdict compatible 0 "events: every version HEAD publishes changed only compatibly, or as declared" \
  "events: an incompatible change" "its tests pass"
echo "  verdicts: a run stopped before its tests, one with no test run, a failed test of the schemas and a passing run," \
  "each said for what it is"
