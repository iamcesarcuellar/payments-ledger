#!/bin/sh
# make test-stack (ADR 143): the full stack under test, with a database, a Kafka and a volume of its own, created afresh
# for the run and removed at its end, also when the run fails. Its phases, in order:
#   0. the observability settings, without a stack: the collector's, Prometheus's rules and the alerts' tests (ADR 212);
#   1. the images of the development stack are built and run again as the stack under test, with an observability
#      container and an Alertmanager of its own, to which every service exports its telemetry (ADR 216);
#   2. the demo data are loaded twice, and the second load must change nothing;
#   3. the examples of the API guide run against it;
#   4. the tests of the stack (whole paths of money, the events through Kafka, the contracts, the simulator, one trace
#      across the request, the database, the outbox, Kafka and the consumer); then every dashboard is checked against
#      the stack: each panel with a title and a unit, each query naming only what exists and answering with data
#      (ADR 211);
#   5. under load, Kafka, each API instance (each relays the outbox) and the worker of each consumer are killed, one at
#      a time and at moments drawn from the run's seed, and one relay is frozen past its hold on a lane; then the test
#      checks that nothing was lost and nothing applied twice;
#   6. make invariants over every organization of the stack, and over one;
#   7. the simulator is stopped while a test checks what the ledger answers without it, and started again;
#   8. last, a record the broker refuses stops its lane, and the problem types only the stack provokes are checked; and
#      the series of the metrics are counted against their cap, each label against its own, and against the catalogue
#      of signals (ADR 207);
#   9. the services' logs, and every attribute, label and log the services sent as telemetry before any sampling, are
#      searched for every secret, token, password, cookie, document and account the run used (ADR 179, 215).
# The rehearsal of the alerts (make test-alerts, ADR 213) is a phase of its own, run only when named: after the demo,
# each fault is provoked under load, and each alert must fire, reach the local test receiver and resolve.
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
# Every service of the stack under test exports its telemetry to the stack's own observability container.
LEDGER_TELEMETRY=true
export LEDGER_TELEMETRY

stack="docker compose --profile stack"
# The two migration jobs run once, before the services that need them, and end; they are listed to be removed too.
services="stack-database stack-kafka stack-migrate stack-simulator-migrate stack-simulator stack-api stack-api-2 stack-worker stack-worker-webhooks stack-worker-reconciliation stack-web stack-observability stack-alertmanager"
marks=backend/tests/target/stack
summary=backend/tests/target/stack-summary.txt
chaos_runner=payments-ledger-stack-chaos
away_runner=payments-ledger-stack-away
alerts_runner=payments-ledger-stack-alerts

say() {
  printf '%s\n' "$*" | tee -a "$summary"
}

# How long each step of the run took, into its summary, which the CI keeps on every run, green included: the time of the
# step that ends, then the one that begins.
step_name=""
step_began=0
step() {
  step_now=$(date +%s)
  [ -z "$step_name" ] || say "  [$((step_now - step_began)) s] $step_name${2:-}"
  step_name=$1
  step_began=$step_now
}

# Whether a phase runs: every one by default; STACK_ONLY=<phase>,<phase> runs only those, to look into one of them
# (rules, demo, guide, tests, dashboards, chaos, invariants, away, last, logs). make test-stack and the CI run them all.
# The rehearsal of the alerts (alerts) runs only when named: make test-alerts.
phase() {
  case ",${STACK_ONLY:-all}," in
    *",$1,"*) return 0 ;;
    *",all,"*) [ "$1" != alerts ] ;;
    *) return 1 ;;
  esac
}

fail() {
  say "  FAILED: $*"
  step "" ", where it failed"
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

# The lines of figures a group's tests print go into the run's summary: Surefire keeps each test class's output in a
# file of its own, written while the group ran.
figures() {
  find "$marks/../surefire-reports" -name '*-output.txt' -newer "$marks/group-$1.started" \
    -exec grep -h -E '^(refused record|chaos load|chaos checks[a-z ,]*|trace|telemetry|alert rehearsal load):' {} + 2>/dev/null \
    | sed 's/^/  /' | tee -a "$summary" || true
}

# Runs a group in the foreground; its summary goes into the run's summary whatever happened. The runner answers on the
# stack's network by its service's name, stack-tests: the one receiver inside the stack its webhooks may reach, by name
# (ADR 170). Groups in the background receive no webhook, and take no name.
run_group() {
  status=0
  touch "$marks/group-$1.started"
  $stack run --rm --no-deps --use-aliases stack-tests $(maven "$1") > "$marks/runner-$1.log" 2>&1 || status=$?
  figures "$1"
  if [ -f "$marks/summary-$1.txt" ]; then cat "$marks/summary-$1.txt" >> "$summary"; fi
  [ "$status" -eq 0 ] || { cat "$marks/runner-$1.log"; fail "the group $1 of the stack's tests (see $marks/runner-$1.log)"; }
}

# Starts a group in the background, in a container of that name, for a phase the script drives.
start_group() {
  touch "$marks/group-$1.started"
  $stack run --detach --no-deps --name "$2" stack-tests $(maven "$1") >/dev/null
}

# Waits for a group started in the background, keeps its output, and fails if it failed.
finish_group() {
  status=$(docker wait "$2")
  docker logs "$2" > "$marks/runner-$1.log" 2>&1 || true
  docker rm --force "$2" >/dev/null 2>&1 || true
  figures "$1"
  if [ -f "$marks/summary-$1.txt" ]; then cat "$marks/summary-$1.txt" >> "$summary"; fi
  [ "$status" -eq 0 ] || { cat "$marks/runner-$1.log"; fail "the group $1 of the stack's tests (see $marks/runner-$1.log)"; }
}

psql_stack() {
  $stack exec -T stack-database psql --quiet --username=ledger --dbname=ledger -At -c "$1"
}

# Every service's log into the run's marks, all read at once; --timestamps adds the time Docker noted to each line.
keep_logs() {
  mkdir -p "$marks/logs"
  reading=""
  for service in $services; do
    $stack logs --no-color ${1:+"$1"} "$service" > "$marks/logs/$service.log" 2>&1 &
    reading="$reading $!"
  done
  # shellcheck disable=SC2086 # the readers' processes are separate words on purpose
  wait $reading || true
}

remove() {
  # The services' logs and states stay with the run's marks, for whoever looks into a failure (the CI keeps them as
  # artifacts).
  mkdir -p "$marks/logs"
  states > "$marks/logs/states.txt" 2>&1 || true
  keep_logs --timestamps
  docker rm --force "$chaos_runner" "$away_runner" "$alerts_runner" >/dev/null 2>&1 || true
  # A rehearsal of the alerts stopped halfway may leave its stutter going and the database frozen.
  if [ -f "$marks/rehearsal-load" ]; then touch "$marks/rehearsal-stutter-done"; fi
  $stack unpause stack-database >/dev/null 2>&1 || true
  # Killed before they are removed: nothing of the stack under test is kept but its logs, and stopping each service
  # would wait for it to close.
  $stack kill $services >/dev/null 2>&1 || true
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
# The machine's own speed, before anything else runs on it, and Kafka's first start below (ADR 237).
say "  $(sh deploy/test/runner.sh)"
step "the images built and the stack under test up, the observability's settings checked meanwhile"

# 0. The observability settings, without a stack nor a network, checked while the images build: neither needs the other.
# The first check that runs the observability image pulls it when this machine lacks it, as the CI's stack job does
# (ADR 222), so that it is pulled while the images build too.
if phase rules; then
  sh deploy/test/observability.sh > "$marks/observability-settings.log" 2>&1 &
  rules=$!
fi

# 1. The images, and the stack under test, which runs the very images this run built (ADR 188).
docker compose build api worker simulator web
if phase rules; then
  wait "$rules" || { cat "$marks/observability-settings.log"; fail "the observability settings (make test-alert-rules)"; }
  tail -n 1 "$marks/observability-settings.log" | tee -a "$summary"
fi
sh deploy/test/same-images.sh record "$marks/images.txt"
$stack up --detach --wait $services
say "  the stack under test is up: $(echo "$services" | wc -w) services"
kafka=$($stack ps --quiet stack-kafka)
say "  $(docker logs --timestamps "$kafka" 2>&1 \
  | sh deploy/test/runner.sh kafka "$(docker inspect --format '{{.State.StartedAt}}' "$kafka")")"
same=$(sh deploy/test/same-images.sh check "$marks/images.txt") || fail "the stack under test runs other images than this run built"
say "  $same"
# No service mounts a volume without a name: every folder its image declares as a volume is mounted by compose (a
# volume of the project, a temporary space or a file), so that taking a stack down and up again leaves the same volumes
# behind. The stacks share their services' mounts, the development stack's Kafka and this one's among them.
unnamed=$(docker inspect --format '{{$service := .Name}}{{range .Mounts}}{{if eq .Type "volume"}}{{$service}} {{.Destination}} {{.Name}}{{println}}{{end}}{{end}}' \
  $($stack ps --all --quiet $services) | awk 'NF && $3 !~ /^payments-ledger_/')
[ -z "$unnamed" ] || fail "a service mounts a volume without a name, which stays behind when its container goes: $unnamed"
say "  no service of the stack mounts a volume without a name"

# 2. The demo data, twice: the second load changes nothing.
fingerprint() {
  $stack exec -T stack-database psql --quiet --username=ledger --dbname=ledger -At < deploy/test/demo-fingerprint.sql
}
load_demo() {
  $stack exec -T stack-database psql --quiet --username=ledger --dbname=ledger < deploy/local/demo-data.sql
  $stack run --rm stack-demo > "$marks/demo-$1.log" 2>&1 || { cat "$marks/demo-$1.log"; fail "make demo's loader, run $1"; }
}
step "the demo data"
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
  step "the API guide's examples"
  $stack run --rm stack-guide > "$marks/api-guide.log" 2>&1 || { cat "$marks/api-guide.log"; fail "the API guide's examples"; }
  tail -n 1 "$marks/api-guide.log" | sed 's/^/  /' | tee -a "$summary"
fi

# 4. The tests of the stack.
if phase tests; then
  step "the stack's tests, then make invariants"
  run_group stack
  measure "the stack's tests done"
  all_running "during the stack's tests"
  # After the paths, make invariants passes over every organization they made (the paths also ask after each one).
  COMPOSE_PROFILES=stack make --no-print-directory invariants WORKER_SERVICE=stack-worker > "$marks/invariants-paths.log" \
    || { cat "$marks/invariants-paths.log"; fail "make invariants after the paths"; }
  say "  make invariants passed after the paths, over the stack's $(psql_stack 'SELECT count(*) FROM identity.organizations') organizations"
fi

# The rehearsal of the alerts, only when named (make test-alerts): each fault under load, each alert fired, received and
# resolved (deploy/test/alerts.sh).
if phase alerts; then
  step "the rehearsal of the alerts"
  . deploy/test/alerts.sh
fi

# Every dashboard against the stack, with what the demo and the tests left in it.
if phase dashboards; then
  step "the dashboards"
  $stack run --rm --no-deps stack-dashboards > "$marks/dashboards.log" 2>&1 \
    || { cat "$marks/dashboards.log"; fail "the dashboards against the stack (see $marks/dashboards.log)"; }
  tail -n 1 "$marks/dashboards.log" | tee -a "$summary"
fi

# 5. Each event, one effect: the chaos under load.
if phase chaos; then
  step "the chaos under load"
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
  step "make invariants"
  COMPOSE_PROFILES=stack make --no-print-directory invariants WORKER_SERVICE=stack-worker > "$marks/invariants-all.log" \
    || { cat "$marks/invariants-all.log"; fail "make invariants over the stack"; }
  one=$(psql_stack "SELECT id FROM identity.organizations WHERE name = 'Demo Marketplace SAS'")
  COMPOSE_PROFILES=stack make --no-print-directory invariants WORKER_SERVICE=stack-worker ORGANIZATION="$one" \
    > "$marks/invariants-one.log" || { cat "$marks/invariants-one.log"; fail "make invariants ORGANIZATION=$one"; }
  say "  make invariants passed over the stack's $(psql_stack 'SELECT count(*) FROM identity.organizations') organizations, and over Demo Marketplace SAS alone"
fi

# 7. The simulator away.
if phase away; then
  step "the simulator away"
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
  step "the last tests"
  run_group stack-last
  all_running "during the last tests"
fi

# Each group of tests that ran says how many deadlocks the stack's database counted, and none did (ADR 126). Phases
# that start no group, as with STACK_ONLY=demo,logs, have no count to read.
step "the deadlocks, the images, the logs and the telemetry checked"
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

# 9. The services' logs, read before the stack is removed, carry none of the values the run used (ADR 179), and neither
# does what they sent as telemetry, kept before any sampling by the stack's observability container (ADR 215).
if phase logs; then
  keep_logs
  checked=$(sh deploy/test/logs.sh "$marks/logs" "$marks/secrets" "$($stack ps --quiet stack-observability)") \
    || { echo "$checked"; fail "the stack's logs or telemetry carry values the run used, or the check had nothing to look for"; }
  say "$checked"
fi
step ""
say "  the stack under test ran in $(( $(date +%s) - started )) s; it is removed now, with its volume"
