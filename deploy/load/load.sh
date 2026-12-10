#!/bin/sh
# The load (docs/performance/README.md, ADR 256 to 258): k6 against the stack under test, through the product's own API, and
# what it measured.
#   load.sh up                brings up the stack the load runs against, from this machine's sources: the stack under test
#                             (make test-stack) with a durable database (deploy/load/compose.yaml);
#   load.sh run <scenario>    runs one scenario on the stack that is up, or brings it up first: sustained, spike, accounts or
#                             steps. After each, it waits until every event has been applied, checks the product
#                             (deploy/load/checks.sql and make invariants), and says what the run measured;
#   load.sh all               brings it up, runs every scenario, and removes it, also when one fails;
#   load.sh trial             a small load on the stack under test that is up, whichever command brought it up, to see that
#                             the load's commands run and that the product's checks hold after it: make test-web runs it,
#                             the CI with it (ADR 268). What it measures is worth nothing, and is judged by nothing;
#   load.sh restore           on the stack that is up, or brings it up first, takes the database back to a copy of it
#                             (deploy/chaos/restore.sh): its data is then only good to be removed;
#   load.sh down              removes it, with its data.
# A scenario fails when it breaks one of the product's objectives, when a check of the product fails, or when the run
# could not offer the load it was asked for. The steps raise the load until an objective breaks, which is what they look
# for; only a check fails them. Everything a run leaves is in target/load/<run>/<scenario>.
#   LOAD_TELEMETRY=off        the services export no telemetry, to know what it costs: the objectives its signals measure
#                             are then not judged;
#   LOAD_PROFILE=on           each Java service keeps a flight recording, left in target/load/jvm when it stops.
# One stack at a time: it refuses to start while the development stack runs.
set -eu
cd "$(dirname "$0")/../.."

# How much each scenario asks for, and for how long: requests a second, and seconds. Each has a limit of its own, after
# which it is stopped and fails. Before the first of them, the stack is warmed up, unmeasured.
WARM_UP_RATE=${WARM_UP_RATE:-20}
WARM_UP_SECONDS=${WARM_UP_SECONDS:-60}
SUSTAINED_RATE=${SUSTAINED_RATE:-100}
SUSTAINED_SECONDS=${SUSTAINED_SECONDS:-300}
SPIKE_RATE=${SPIKE_RATE:-50}
SPIKE_PEAK=${SPIKE_PEAK:-4}
SPIKE_SECONDS=${SPIKE_SECONDS:-30}
ACCOUNTS_RATE=${ACCOUNTS_RATE:-200}
ACCOUNTS_SECONDS=${ACCOUNTS_SECONDS:-60}
STEPS=${STEPS:-100 200 300 400 600 800 1000}
STEP_SECONDS=${STEP_SECONDS:-60}
TRIAL_RATE=${TRIAL_RATE:-10}
TRIAL_SECONDS=${TRIAL_SECONDS:-15}
# How long the events of a run may take to be applied after it, in seconds.
QUIET_SECONDS=${QUIET_SECONDS:-600}

LEDGER_TEST_USER=$(id -u):$(id -g)
case "${LOAD_TELEMETRY:-on}" in
  on) LEDGER_TELEMETRY=true ;;
  off) LEDGER_TELEMETRY=false ;;
  *) echo "LOAD_TELEMETRY is on or off, not $LOAD_TELEMETRY." >&2; exit 2 ;;
esac
export LEDGER_TEST_USER LEDGER_TELEMETRY

results=target/load
LOAD_RUN=${LOAD_RUN:-$(date -u +%Y%m%dT%H%M%SZ)}
compose="docker compose --file compose.yaml --file deploy/load/compose.yaml --file $results/jvm.yaml --profile stack"
java_services="stack-api stack-api-2 stack-worker stack-worker-webhooks stack-worker-reconciliation stack-simulator"
services="stack-database stack-kafka stack-migrate stack-simulator-migrate $java_services stack-observability stack-alertmanager"
runner=payments-ledger-load
watchers=""

say() {
  printf '%s\n' "$*"
}

fail() {
  say "  FAILED: $*" >&2
  exit 1
}

now() {
  date +%s%3N
}

psql_load() {
  $compose exec -T stack-database psql --quiet --username=ledger --dbname=ledger --set=ON_ERROR_STOP=1 -At "$@"
}

. deploy/load/checks.sh

# An objective's target, and the time money-latency and event-delivery give, as Prometheus's rules say them.
objective() {
  awk -v name="$1" '/expr: vector\(/ { gsub(/[^0-9.]/, ""); target = $0 } $1 == "slo:" && $2 == name && target != "" { print target; exit }' \
    deploy/observability/rules/objectives.yaml
}
money_seconds=$(sed -n 's/.*duration_seconds_bucket{le="\([0-9.]*\)".*/\1/p' deploy/observability/rules/objectives.yaml | head -n 1)
delivery_seconds=$(sed -n 's/.*delivery_delay_seconds_bucket{le="\([0-9.]*\)".*/\1/p' deploy/observability/rules/objectives.yaml | head -n 1)

# The entry point of each Java service with what the run asks its JVM for, besides its image's own options: the log of its
# garbage collector and, with LOAD_PROFILE=on, a flight recording of its last minutes, with what the JVM takes outside its
# heap. A recording takes memory of its own, beside the heap, which grows with the load: its containers then get more than
# the product gives them (ADR 261). Not in the environment, which the small JVMs beside the service (its health check, the
# worker's operations) would take too.
jvm_options() {
  options='"-Xlog:gc:file=/diagnostics/gc.log:utctime:filecount=0"'
  if [ "${LOAD_PROFILE:-off}" = on ]; then
    options="$options, \"-XX:NativeMemoryTracking=summary\", \"-XX:FlightRecorderOptions:repository=/diagnostics,maxchunksize=1m\", \"-XX:StartFlightRecording:name=load,settings=default,maxage=15m,maxsize=512m\""
  fi
  echo "services:"
  for service in $java_services; do
    case "$service" in
      stack-api*) image=payments-ledger-api ;;
      stack-worker*) image=payments-ledger-worker ;;
      *) image=payments-ledger-simulator ;;
    esac
    echo "  $service:"
    docker image inspect --format '{{json .Config.Entrypoint}}' "$image" | sed "s|\"-jar\"|$options, \"-jar\"|; s|^|    entrypoint: |"
    if [ "${LOAD_PROFILE:-off}" = on ]; then
      echo "    mem_limit: 1280m"
      echo "    memswap_limit: 1280m"
    fi
  done
}

up() {
  if [ -n "$(docker compose ps --quiet --status running postgres kafka api worker simulator web 2>/dev/null)" ]; then
    echo "The development stack is running: docker compose stop, or make down, first. One stack at a time." >&2
    exit 1
  fi
  mkdir -p "$results"
  say "The stack for the load:"
  docker compose build --quiet api worker simulator
  for service in $java_services; do
    mkdir -p "$results/jvm/$service"
    # The JVMs write there as their images' user.
    chmod 0777 "$results/jvm/$service"
  done
  jvm_options > "$results/jvm.yaml"
  # shellcheck disable=SC2086 # the command and the services are separate words on purpose
  $compose up --detach --wait --quiet-pull $services
  psql_load -c "CREATE EXTENSION IF NOT EXISTS pg_stat_statements" >/dev/null
  # A minute of light load that is not measured, as the JVMs compile what they run and each job runs for the first time:
  # until it does, it reads as failing.
  folder=$results/warm-up
  rm -rf "$folder"
  mkdir -p "$folder"
  began=$(now)
  k6 "$folder" sustained.js $((WARM_UP_SECONDS + 240)) "LOAD_RUN=warm-up-$began" "LOAD_RATE=$WARM_UP_RATE" \
    "LOAD_DURATION=${WARM_UP_SECONDS}s"
  stop_watching
  quiet "$began" >/dev/null
  rm -rf "$folder"
  say "  up: $(echo "$services" | wc -w | tr -d ' ') services, the database durable, telemetry ${LOAD_TELEMETRY:-on}, warmed up"
}

is_up() {
  [ -f "$results/jvm.yaml" ] && [ -n "$($compose ps --quiet --status running stack-api-2 2>/dev/null)" ]
}

# Nothing of it is kept but target/load: each container is killed, its volumes removed with it.
down() {
  [ -f "$results/jvm.yaml" ] || { mkdir -p "$results"; echo "services: {}" > "$results/jvm.yaml"; }
  docker rm --force "$runner" >/dev/null 2>&1 || true
  # Killed, a JVM leaves its flight recording in the folder it was written to, which a stop would remove.
  # shellcheck disable=SC2086 # the command and the services are separate words on purpose
  $compose kill $services >/dev/null 2>&1 || true
  # shellcheck disable=SC2086 # the command and the services are separate words on purpose
  $compose rm --stop --force --volumes $services >/dev/null 2>&1 || true
  docker volume rm payments-ledger_stack-kafka-data payments-ledger_load-database >/dev/null 2>&1 || true
  rm -f "$results/jvm.yaml"
}

# The name and the control group of each container of the project that runs.
control_groups() {
  docker ps --no-trunc --filter label=com.docker.compose.project=payments-ledger --format '{{.ID}} {{.Names}}' \
    | while read -r id name; do
      for folder in "/sys/fs/cgroup/system.slice/docker-$id.scope" "/sys/fs/cgroup/docker/$id"; do
        if [ -d "$folder" ]; then
          echo "$name $folder"
          break
        fi
      done
    done
}

stop_watching() {
  for watcher in $watchers; do
    kill "$watcher" 2>/dev/null || true
    wait "$watcher" 2>/dev/null || true
  done
  watchers=""
  psql_load -c "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE application_name = 'load-watch'" >/dev/null 2>&1 || true
}

# One run of k6: <folder> <script> <limit in seconds> [variable=value...]. Its raw data, its summary and what every
# container and the database did meanwhile stay in the folder. Answers k6's own status: 99 when a threshold broke.
k6() {
  folder=$1
  script=$2
  limit=$3
  shift 3
  inside=/results/${folder#"$results"/}
  set -- "$@" "LOAD_SUMMARY=$inside/k6.json" "MONEY_AVAILABILITY=$(objective money-availability)" \
    "MONEY_LATENCY=$(objective money-latency)" "MONEY_LATENCY_SECONDS=$money_seconds"
  variables=""
  for variable in "$@"; do variables="$variables --env $variable"; done
  docker rm --force "$runner" >/dev/null 2>&1 || true
  # shellcheck disable=SC2086 # the command and the variables' options are separate words on purpose
  $compose run --detach --no-deps --name "$runner" $variables stack-load run --quiet --out "csv=$inside/raw.csv.gz" \
    "/load/$script" >/dev/null
  control_groups > "$folder/groups.txt"
  sh deploy/load/watch.sh "$folder/groups.txt" "$folder/containers.csv" &
  watchers="$watchers $!"
  psql_load < deploy/load/database.sql > "$folder/database.csv" 2>"$folder/database.log" &
  watchers="$watchers $!"
  status=$(timeout "$limit" docker wait "$runner") || status=timeout
  docker logs "$runner" > "$folder/k6.log" 2>&1 || true
  docker rm --force "$runner" >/dev/null 2>&1 || true
  if [ "$status" = timeout ]; then
    stop_watching
    fail "the load did not end within its limit of $limit s (see $folder/k6.log)"
  fi
  case "$status" in
    0 | 99) ;;
    *)
      stop_watching
      cat "$folder/k6.log" >&2
      fail "k6 ended with $status (see $folder/k6.log)"
      ;;
  esac
}

# The services that stopped, each with how: one the kernel killed for its memory ended with 137.
stopped() {
  for service in $java_services stack-database stack-kafka; do
    docker inspect --format '{{if not .State.Running}}{{slice .Name 1}} ended with {{.State.ExitCode}}{{if .State.OOMKilled}}, killed for its memory{{end}}. {{end}}' \
      "payments-ledger-$service-1" 2>/dev/null || true
  done
}

# Waits until every event since an instant has been published and applied; answers the instant it was so. A service that
# stopped leaves events that nothing applies: it fails at once.
quiet() {
  deadline=$(($(date +%s) + QUIET_SECONDS))
  until [ "$(psql_load --set=since="$1" < deploy/load/waiting.sql)" = 0 ]; do
    gone=$(stopped)
    [ -z "$gone" ] || fail "a service stopped under the load: $gone"
    if [ "$(date +%s)" -ge "$deadline" ]; then
      fail "events still wait $QUIET_SECONDS s after the load: $(psql_load --set=since="$1" < deploy/load/waiting.sql)"
    fi
    sleep 1
  done
  now
}

# The product after the load: the ledger's own lines, then its invariants, each of them evaluated and held.
check() {
  broken=$(checked psql_load "$began" "$1/checks.txt" "$QUIET_SECONDS")
  [ -z "$broken" ] || fail "the product's checks: $broken"
  # A rule waits while what it reads is on its way: asked again until every one of them can be evaluated.
  deadline=$(($(date +%s) + QUIET_SECONDS))
  until COMPOSE_PROFILES=stack make --no-print-directory invariants WORKER_SERVICE=stack-worker > "$1/invariants.json" 2>&1 \
    && grep -q '"rulesNotEvaluable":0' "$1/invariants.json" && grep -q '"organizationsBusy":0' "$1/invariants.json"; do
    if grep -q '"organizationsFailing":[1-9]' "$1/invariants.json" || [ "$(date +%s)" -ge "$deadline" ]; then
      fail "make invariants (see $1/invariants.json)"
    fi
    sleep 5
  done
}

# One scenario, or one step of them: <name> <script> <limit> [variable=value...].
measure() {
  name=$1
  script=$2
  limit=$3
  shift 3
  folder=$results/$LOAD_RUN/$name
  rm -rf "$folder"
  mkdir -p "$folder"
  say "$name:"
  sh deploy/load/machine.sh > "$folder/machine.json"
  # What the statements cost, which only the load's own database counts.
  counted=$(psql_load -c "SELECT count(*) FROM pg_extension WHERE extname = 'pg_stat_statements'")
  [ "$counted" = 0 ] || psql_load -c "SELECT pg_stat_statements_reset()" >/dev/null
  began=$(now)
  k6 "$folder" "$script" "$limit" "LOAD_RUN=$LOAD_RUN-$name" "$@"
  ended=$(now)
  caught_up=$(quiet "$began") || { stop_watching; exit 1; }
  stop_watching
  [ "$counted" = 0 ] || psql_load -F "$(printf '\t')" -c "SELECT calls, round(total_exec_time), round(mean_exec_time::numeric, 3), rows, regexp_replace(query, '\s+', ' ', 'g')
    FROM pg_stat_statements ORDER BY total_exec_time DESC LIMIT 40" > "$folder/statements.tsv"
  check "$folder"
  cat > "$folder/run.json" << EOF
{"run": "$LOAD_RUN", "scenario": "$name", "script": "$script", "settings": "$*", "began": $began, "ended": $ended,
 "caughtUp": $caught_up, "telemetry": "${LOAD_TELEMETRY:-on}", "moneySeconds": $money_seconds, "deliverySeconds": $delivery_seconds,
 "objectives": {"money-availability": $(objective money-availability), "money-latency": $(objective money-latency),
  "event-delivery": $(objective event-delivery), "event-backlog": $(objective event-backlog), "background-work": $(objective background-work)}}
EOF
  # What it measured, and whether it kept the objectives.
  kept=yes
  $compose run --rm --no-deps stack-figures node /load/figures.mjs "/results/$LOAD_RUN/$name" || {
    [ "$?" -eq 3 ] || fail "the figures of $name could not be read"
    kept=no
  }
}

scenario() {
  case "$1" in
    sustained)
      measure sustained sustained.js $((SUSTAINED_SECONDS + 240)) "LOAD_RATE=$SUSTAINED_RATE" "LOAD_DURATION=${SUSTAINED_SECONDS}s"
      [ "$kept" = yes ] || fail "the sustained load broke an objective"
      ;;
    spike)
      measure spike spike.js $((SPIKE_SECONDS + 370)) "LOAD_RATE=$SPIKE_RATE" "LOAD_PEAK=$SPIKE_PEAK" "LOAD_DURATION=${SPIKE_SECONDS}s"
      [ "$kept" = yes ] || fail "the spike broke an objective"
      ;;
    accounts)
      measure accounts accounts.js $((ACCOUNTS_SECONDS * 3 + 280)) "LOAD_RATE=$ACCOUNTS_RATE" "LOAD_DURATION=${ACCOUNTS_SECONDS}s"
      [ "$kept" = yes ] || fail "the hot accounts broke an objective"
      ;;
    steps)
      for rate in $STEPS; do
        measure "steps-$rate" sustained.js $((STEP_SECONDS + 240)) "LOAD_RATE=$rate" "LOAD_DURATION=${STEP_SECONDS}s"
        if [ "$kept" = no ]; then
          say "  the steps stop here: $rate requests a second broke an objective"
          break
        fi
      done
      ;;
    *)
      echo "A scenario is sustained, spike, accounts or steps, not $1." >&2
      exit 2
      ;;
  esac
}

trial() {
  [ ! -f "$results/jvm.yaml" ] || fail "the load's own stack is up: load.sh run <scenario>"
  mkdir -p "$results"
  trap 'stop_watching; docker rm --force "$runner" >/dev/null 2>&1 || true; rm -f "$results/jvm.yaml"' EXIT
  trap 'exit 130' INT
  trap 'exit 143' TERM
  echo "services: {}" > "$results/jvm.yaml"
  [ -n "$($compose ps --quiet --status running stack-api-2 2>/dev/null)" ] || fail "no stack under test is up"
  LOAD_TELEMETRY=off
  QUIET_SECONDS=120
  measure trial sustained.js 180 LOAD_ORGANIZATIONS=1 LOAD_CUSTOMERS=10 "LOAD_RATE=$TRIAL_RATE" "LOAD_DURATION=${TRIAL_SECONDS}s" \
    > "$results/trial.txt"
  say "  the load's commands run: $TRIAL_RATE requests a second for $TRIAL_SECONDS s, and the product's checks hold"
}

case "${1:-}" in
  up) up ;;
  down) down ;;
  run)
    is_up || up
    trap 'stop_watching; docker rm --force "$runner" >/dev/null 2>&1 || true' EXIT
    trap 'exit 130' INT
    trap 'exit 143' TERM
    scenario "${2:?usage: load.sh run <scenario>}"
    ;;
  trial) trial ;;
  all)
    trap 'stop_watching; down' EXIT
    trap 'exit 130' INT
    trap 'exit 143' TERM
    started=$(date +%s)
    down
    up
    # Each scenario in a run of its own, so that one that fails does not hide what the others would say.
    export LOAD_RUN
    failed=""
    for each in sustained spike accounts steps; do
      sh deploy/load/load.sh run "$each" || failed="$failed $each"
    done
    took="$(( $(date +%s) - started )) s: $results/$LOAD_RUN"
    [ -z "$failed" ] || fail "the load's whole set took $took; what failed:$failed"
    say "The load's whole set passed in $took"
    ;;
  restore)
    is_up || up
    trap 'exit 130' INT
    trap 'exit 143' TERM
    . deploy/chaos/restore.sh
    ;;
  *)
    echo "usage: load.sh up | run <sustained|spike|accounts|steps> | all | trial | restore | down" >&2
    exit 2
    ;;
esac
