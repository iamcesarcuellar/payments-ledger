#!/bin/sh
# make test-stack (ADR 143): the full stack under test, with a database, a Kafka and a volume of its own, created afresh
# for the run and removed at its end, also when the run fails. Its phases, in order:
#   1. the images of the development stack are built and run again as the stack under test;
#   2. the demo data are loaded twice, and the second load must change nothing;
#   3. the examples of the API guide run against it;
#   4. the tests of the stack (whole paths of money, the events through Kafka, the contracts, the simulator);
#   5. under load, Kafka, each API instance (each relays the outbox) and the worker of each consumer are killed, one at
#      a time and at moments drawn from the run's seed, and one relay is frozen past its hold on a lane; then the test
#      checks that nothing was lost and nothing applied twice;
#   6. make invariants over every organization of the stack, and over one;
#   7. the simulator is stopped while a test checks what the ledger answers without it, and started again;
#   8. last, a record the broker refuses stops its lane, and the problem types only the stack provokes are checked;
#   9. the services' logs are searched for every secret, token, password, cookie, document and account the run used.
# SEED=<number> repeats the run's random choices; the summary prints the seed. It refuses to start while the development
# stack runs: one stack at a time.
set -eu
cd "$(dirname "$0")/../.."

SEED=${SEED:-}
if [ -z "$SEED" ]; then
  SEED=$(od -An -N4 -tu4 /dev/urandom | tr -d ' ')
fi
LEDGER_TEST_USER=${LEDGER_TEST_USER:-$(id -u):$(id -g)}
export LEDGER_TEST_USER

stack="docker compose --profile stack"
# The two migration jobs run once, before the services that need them, and end; they are listed to be removed too.
services="stack-database stack-kafka stack-migrate stack-simulator-migrate stack-simulator stack-api stack-api-2 stack-worker stack-worker-webhooks stack-worker-reconciliation stack-web"
marks=backend/tests/target/stack
summary=backend/tests/target/stack-summary.txt
chaos_runner=payments-ledger-stack-chaos
away_runner=payments-ledger-stack-away

say() {
  printf '%s\n' "$*" | tee -a "$summary"
}

# Whether a phase runs: every one by default; STACK_ONLY=<phase>,<phase> runs only those, to look into one of them
# (demo, guide, tests, chaos, invariants, away, last, logs). make test-stack and the CI run them all.
phase() {
  case ",${STACK_ONLY:-all}," in
    *",all,"* | *",$1,"*) return 0 ;;
    *) return 1 ;;
  esac
}

fail() {
  say "  FAILED: $*"
  exit 1
}

# The state of every service of the stack, and its memory, processor and processes (each container has a cap on them,
# ADR 177), into the run's logs. A service that stopped without the script stopping it is a failure of the run, with
# its exit code and whether the kernel killed it for its memory limit (exit 137).
states() {
  mkdir -p "$marks/logs"
  for id in $($stack ps --all --quiet $services); do
    docker inspect --format '{{.Name}} {{.State.Status}} exit={{.State.ExitCode}} oom-killed={{.State.OOMKilled}}' "$id"
  done
}
measure() {
  mkdir -p "$marks/logs"
  {
    printf '%s %s\n' "$(date -u +%H:%M:%S)" "$1"
    docker stats --no-stream --format '  {{.Name}} {{.MemUsage}} {{.CPUPerc}} pids={{.PIDs}}' $($stack ps --quiet $services)
    printf '  the database data and WAL in memory: %s\n' \
      "$($stack exec -T stack-database df -h /var/lib/postgresql | awk 'NR == 2 {print $3 " of " $2}')"
  } >> "$marks/logs/stats.txt" 2>&1 || true
}
all_running() {
  # The two migration jobs end once they have run (ADR 176): only one that ended well is left out.
  stopped=$(states | grep -v ' running ' \
    | grep -v -E '^/payments-ledger-stack-(simulator-)?migrate-1 exited exit=0 ' || true)
  [ -z "$stopped" ] || fail "a service of the stack stopped $1, and the script did not stop it: $stopped"
}

# A number from lo to hi, drawn from the run's seed and the draw's name: the same seed draws the same numbers.
draw() {
  awk -v seed="$SEED" -v name="$1" -v lo="$2" -v hi="$3" 'BEGIN {
    n = 0; for (i = 1; i <= length(name); i++) n = (n * 31 + index("abcdefghijklmnopqrstuvwxyz-0123456789", substr(name, i, 1))) % 1000003;
    srand((seed + n) % 2147483647); print int(lo + rand() * (hi - lo + 1)) }'
}

# Waits, asking every second, until a mark exists; fails after the limit, in seconds, or as soon as the runner that should
# leave the mark has ended without it.
await_mark() {
  waited=0
  until [ -f "$marks/$1" ]; do
    [ "$waited" -lt "$2" ] || fail "the mark $1 did not come in $2 s"
    if [ "$(docker inspect --format '{{.State.Running}}' "$3" 2>/dev/null)" != "true" ]; then
      docker logs "$3" 2>&1 | tail -n 40
      fail "the runner $3 ended before leaving the mark $1"
    fi
    sleep 1
    waited=$((waited + 1))
  done
}

# The Maven command of the stack's tests, for a group of them: the pinned JDK, as the host's user.
maven() {
  echo ./mvnw --batch-mode --no-transfer-progress --quiet -P tests -pl tests -am test \
    -Dsurefire.failIfNoSpecifiedTests=false -Dledger.tests.seed="$SEED" -Dledger.tests.database=stack \
    -Dledger.tests.api=http://web:8080 -Dledger.tests.excluded= -Dgroups="$1" \
    -Dledger.tests.summary=/workspace/tests/target/stack/summary-"$1".txt
}

# Runs a group in the foreground; its summary goes into the run's summary whatever happened. The runner answers on the
# stack's network by its service's name, stack-tests: the one receiver inside the stack its webhooks may reach, by name
# (ADR 170). Groups in the background receive no webhook, and take no name.
run_group() {
  status=0
  $stack run --rm --no-deps --use-aliases stack-tests $(maven "$1") > "$marks/runner-$1.log" 2>&1 || status=$?
  grep -E '^(refused record|chaos load):' "$marks/runner-$1.log" | sed 's/^/  /' | tee -a "$summary" || true
  if [ -f "$marks/summary-$1.txt" ]; then cat "$marks/summary-$1.txt" >> "$summary"; fi
  [ "$status" -eq 0 ] || { cat "$marks/runner-$1.log"; fail "the group $1 of the stack's tests (see $marks/runner-$1.log)"; }
}

# Starts a group in the background, in a container of that name, for a phase the script drives.
start_group() {
  $stack run --detach --no-deps --name "$2" stack-tests $(maven "$1") >/dev/null
}

# Waits for a group started in the background, keeps its output, and fails if it failed.
finish_group() {
  status=$(docker wait "$2")
  docker logs "$2" > "$marks/runner-$1.log" 2>&1 || true
  docker rm --force "$2" >/dev/null 2>&1 || true
  grep -E '^(refused record|chaos load):' "$marks/runner-$1.log" | sed 's/^/  /' | tee -a "$summary" || true
  if [ -f "$marks/summary-$1.txt" ]; then cat "$marks/summary-$1.txt" >> "$summary"; fi
  [ "$status" -eq 0 ] || { cat "$marks/runner-$1.log"; fail "the group $1 of the stack's tests (see $marks/runner-$1.log)"; }
}

psql_stack() {
  $stack exec -T stack-database psql --quiet --username=ledger --dbname=ledger -At -c "$1"
}

remove() {
  # The services' logs and states stay with the run's marks, for whoever looks into a failure (the CI keeps them as
  # artifacts).
  mkdir -p "$marks/logs"
  states > "$marks/logs/states.txt" 2>&1 || true
  for service in $services; do
    $stack logs --no-color --timestamps "$service" > "$marks/logs/$service.log" 2>&1 || true
  done
  docker rm --force "$chaos_runner" "$away_runner" >/dev/null 2>&1 || true
  $stack rm --stop --force --volumes $services >/dev/null 2>&1 || true
  docker volume rm payments-ledger_stack-kafka-data >/dev/null 2>&1 || true
  # The secrets the tests noted for the check of the logs never stay with the run's marks.
  rm -rf "$marks/secrets"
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
rm -rf "$marks" "$summary"
mkdir -p "$marks"
# The Maven repository's folder belongs to the host's user, also when its volume or its folder was just created as root.
docker compose --profile test run --rm --no-deps --user 0:0 --entrypoint chown tests "$LEDGER_TEST_USER" /maven
started=$(date +%s)
say "payments-ledger stack tests: seed $SEED"

# 1. The images, and the stack under test, which runs the very images this run built (ADR 188).
docker compose build api worker simulator web
sh deploy/test/same-images.sh record "$marks/images.txt"
$stack up --detach --wait $services
say "  the stack under test is up: $(echo "$services" | wc -w) services"
same=$(sh deploy/test/same-images.sh check "$marks/images.txt") || fail "the stack under test runs other images than this run built"
say "  $same"

# 2. The demo data, twice: the second load changes nothing.
fingerprint() {
  psql_stack "SELECT string_agg(name || ' ' || counts, '; ' ORDER BY name) FROM (
    SELECT o.name, concat_ws('/',
      (SELECT count(*) FROM ledger.entries e WHERE e.organization_id = o.id),
      (SELECT coalesce(sum(l.amount), 0) FROM ledger.entry_lines l WHERE l.organization_id = o.id),
      (SELECT count(*) FROM ledger.holds h WHERE h.organization_id = o.id),
      (SELECT count(*) FROM payments.incoming_payments p WHERE p.organization_id = o.id),
      (SELECT count(*) FROM payouts.payouts p WHERE p.organization_id = o.id),
      (SELECT count(*) FROM webhooks.endpoints w WHERE w.organization_id = o.id),
      (SELECT count(*) FROM reconciliation.files f WHERE f.organization_id = o.id),
      (SELECT count(*) FROM reconciliation.differences d WHERE d.organization_id = o.id),
      (SELECT count(*) FROM identity.api_tokens t WHERE t.organization_id = o.id)) AS counts
    FROM identity.organizations o WHERE o.name LIKE 'Demo %') demo"
}
load_demo() {
  $stack exec -T stack-database psql --quiet --username=ledger --dbname=ledger < deploy/local/demo-data.sql
  $stack run --rm stack-demo > "$marks/demo-$1.log" 2>&1 || { cat "$marks/demo-$1.log"; fail "make demo's loader, run $1"; }
}
load_demo 1
first=$(fingerprint)
if phase demo; then
  load_demo 2
  second=$(fingerprint)
  [ -n "$first" ] && [ "$first" = "$second" ] || fail "the demo data changed when loaded again: $first | $second"
  say "  demo data loaded twice on a fresh stack, the second load changed nothing (entries/lines/holds/payments/payouts/webhooks/files/differences/tokens): $first"
fi

# 3. The examples of the API guide.
if phase guide; then
  $stack run --rm stack-guide > "$marks/api-guide.log" 2>&1 || { cat "$marks/api-guide.log"; fail "the API guide's examples"; }
  tail -n 1 "$marks/api-guide.log" | sed 's/^/  /' | tee -a "$summary"
fi

# 4. The tests of the stack.
if phase tests; then
  run_group stack
  measure "the stack's tests done"
  all_running "during the stack's tests"
  # After the paths, make invariants passes over every organization they made (the paths also ask after each one).
  COMPOSE_PROFILES=stack make --no-print-directory invariants WORKER_SERVICE=stack-worker > "$marks/invariants-paths.log" \
    || { cat "$marks/invariants-paths.log"; fail "make invariants after the paths"; }
  say "  make invariants passed after the paths, over the stack's $(psql_stack 'SELECT count(*) FROM identity.organizations') organizations"
fi

# 5. Each event, one effect: the chaos under load.
if phase chaos; then
  start_group stack-chaos "$chaos_runner"
  await_mark load-started 900 "$chaos_runner"
  measure "load started"
  for piece in stack-kafka stack-api stack-worker stack-api-2 stack-worker-webhooks stack-worker-reconciliation; do
    wait=$(draw "before-$piece" 3 15)
    down=$(draw "down-$piece" 1 6)
    sleep "$wait"
    measure "before $piece is killed"
    say "  chaos: $piece killed (SIGKILL) at $(date -u +%H:%M:%S), $wait s after the step before; started again $down s later"
    $stack kill --signal SIGKILL "$piece" >/dev/null
    sleep "$down"
    $stack up --detach --wait --no-deps --no-recreate "$piece" >/dev/null
  done
  pause=$(draw "pause" 20 30)
  say "  chaos: stack-api-2 frozen at $(date -u +%H:%M:%S) for $pause s, past its relay's hold of 15 s on a lane"
  $stack pause stack-api-2 >/dev/null
  sleep "$pause"
  measure "stack-api-2 frozen"
  $stack unpause stack-api-2 >/dev/null
  touch "$marks/kills-done"
  finish_group stack-chaos "$chaos_runner"
  measure "chaos done"
  all_running "during the chaos"
fi

# 6. make invariants over every organization of the stack, and over one.
if phase invariants; then
  COMPOSE_PROFILES=stack make --no-print-directory invariants WORKER_SERVICE=stack-worker > "$marks/invariants-all.log" \
    || { cat "$marks/invariants-all.log"; fail "make invariants over the stack"; }
  one=$(psql_stack "SELECT id FROM identity.organizations WHERE name = 'Demo Marketplace SAS'")
  COMPOSE_PROFILES=stack make --no-print-directory invariants WORKER_SERVICE=stack-worker ORGANIZATION="$one" \
    > "$marks/invariants-one.log" || { cat "$marks/invariants-one.log"; fail "make invariants ORGANIZATION=$one"; }
  say "  make invariants passed over the stack's $(psql_stack 'SELECT count(*) FROM identity.organizations') organizations, and over Demo Marketplace SAS alone"
fi

# 7. The simulator away.
if phase away; then
  start_group stack-away "$away_runner"
  await_mark away-ready 900 "$away_runner"
  $stack stop stack-simulator >/dev/null
  touch "$marks/simulator-stopped"
  await_mark away-done 300 "$away_runner"
  $stack up --detach --wait --no-deps --no-recreate stack-simulator >/dev/null
  touch "$marks/simulator-back"
  finish_group stack-away "$away_runner"
  all_running "while the simulator was away, or after it came back"
fi

# 8. Last: a record the broker refuses, and the problem types only the stack provokes.
if phase last; then
  run_group stack-last
  all_running "during the last tests"
fi

# Each group of tests that ran says how many deadlocks the stack's database counted, and none did (ADR 126). Phases
# that start no group, as with STACK_ONLY=demo,logs, have no count to read.
ran=""
if phase tests; then ran="$ran stack"; fi
if phase chaos; then ran="$ran stack-chaos"; fi
if phase away; then ran="$ran stack-away"; fi
if phase last; then ran="$ran stack-last"; fi
for group in $ran; do
  if ! grep -qs "the stack's database counted 0 deadlocks" "$marks/summary-$group.txt"; then
    fail "the stack's database counted deadlocks, or the group $group did not say (ADR 126)"
  fi
done

# After every piece killed and started again, the stack still runs the images this run built.
same=$(sh deploy/test/same-images.sh check "$marks/images.txt") || fail "the stack under test ran other images than this run built"
say "  at the end, $same"

# 9. The services' logs, read before the stack is removed, carry none of the values the run used (ADR 179).
if phase logs; then
  mkdir -p "$marks/logs"
  for service in $services; do
    $stack logs --no-color "$service" > "$marks/logs/$service.log" 2>&1 || true
  done
  checked=$(sh deploy/test/logs.sh "$marks/logs" "$marks/secrets") \
    || { echo "$checked"; fail "the stack's logs carry values the run used, or the check had nothing to look for"; }
  say "$checked"
fi
say "  the stack under test ran in $(( $(date +%s) - started )) s; it is removed now, with its volume"
