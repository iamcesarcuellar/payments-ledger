# The rehearsal of the alerts (make test-alerts, ADR 213): a phase of deploy/test/stack.sh, which sources this file and
# lends it its stack, its marks and its helpers. The stack under test runs with the rehearsal's windows and paces
# (deploy/observability/windows/rehearsal.yaml and rehearsal.env): the rules and alerts are the operating ones. Under a
# steady load of money operations (AlertRehearsalLoadTest), four rounds provoke faults with what the product already
# has: (1) the simulator stopped, an invariant broken in the test database, a consumer's drill and a lane of the outbox
# stopped at a seal's event the topic refuses; (2) the three workers stopped, and started again with events waiting; (3) the
# database frozen under a surge of requests; (4) the database stuttering. Each alert a round names must fire within its
# limit and reach the local test receiver (Loki, service_name alert-receiver); then the round removes its faults, and
# each must resolve, there and at the receiver, before the next round starts with no alert active and every resolution
# at the receiver. The table of the rehearsal goes into the summary and into target/stack/alerts.txt.

observability=$($stack ps --quiet stack-observability)
table="$marks/alerts.txt"
docker exec "$observability" grep -q 'in the rehearsal of the alerts' /otel-lgtm/windows.yaml \
  || fail "the rehearsal runs with its own windows of the objectives: make test-alerts"

prometheus() {
  docker exec "$observability" curl -sf -G http://127.0.0.1:9090/api/v1/query --data-urlencode "query=$1"
}
# Each answers only from an answer of Prometheus: no answer is neither firing nor quiet.
firing() {
  prometheus "ALERTS{alertname=\"$1\",alertstate=\"firing\"}" | grep -q '"result":\[{'
}
resolved() {
  prometheus "ALERTS{alertname=\"$1\"}" | grep -q '"result":\[\]'
}
# Quiet: no alert pending or firing, and the local test receiver told of every alert's resolution. Alertmanager notifies
# an alert that fires again only once it has sent the alert's resolution, at its group's next interval: a round started
# before that would see one of its alerts fire, a side effect of the round before, and never notified.
quiet() {
  prometheus 'ALERTS' | grep -q '"result":\[\]' && receiver_told_resolved
}
# Per alert, 1 when the last notification the local test receiver kept says firing, 0 when it says resolved.
receiver_last_told='last_over_time({service_name="alert-receiver"} | json status="status", alertname="groupLabels.alertname" | label_format firing=`{{ if eq .status "firing" }}1{{ else }}0{{ end }}` | unwrap firing [2h]) by (alertname)'
receiver_told() {
  docker exec "$observability" curl -sf -G http://127.0.0.1:3100/loki/api/v1/query \
    --data-urlencode "query=$receiver_last_told"
}
# Only from an answer of Loki: no answer is not quiet.
receiver_told_resolved() {
  receiver_answer=$(receiver_told) && echo "$receiver_answer" | grep -q '"status":"success"' \
    && ! echo "$receiver_answer" | grep -q ',"1"\]'
}
told_firing() {
  receiver_told | grep -o '"alertname":"[^"]*"},"value":\[[0-9.]*,"1"\]' | sed 's/"alertname":"//; s/".*//' \
    | sort -u | tr '\n' ' '
}
firing_now() {
  prometheus 'ALERTS{alertstate="firing"}' | grep -o '"alertname":"[^"]*"' | sed 's/"alertname":"//; s/"$//' | sort -u \
    | tr '\n' ' '
}
# Whether the local test receiver kept a notification of the alert, firing or resolved, since the given instant.
received() {
  docker exec "$observability" curl -sf -G http://127.0.0.1:3100/loki/api/v1/query_range \
    --data-urlencode "query={service_name=\"alert-receiver\"} |= \`\"alertname\":\"$1\"\` |= \`\"status\":\"$2\"\`" \
    --data-urlencode "start=${3}000000000" --data-urlencode "limit=1" | grep -q '"values":\[\['
}
severity() {
  awk -v name="$1" '$1 == "-" && $2 == "alert:" { inside = ($3 == name) } inside && $1 == "severity:" { print $2; exit }' \
    deploy/observability/rules/alerts.yaml
}
# Kafka's own tools, in a container of their own on the stack's network, so that the broker keeps its memory.
kafka_tool() {
  docker run --rm --network payments-ledger_stack --memory 512m --cap-drop ALL --security-opt no-new-privileges \
    --env KAFKA_HEAP_OPTS=-Xmx256m "$(docker inspect --format '{{.Config.Image}}' "$($stack ps --quiet stack-kafka)")" "$@"
}
# The worker's operations of the events, on the stack's worker that runs the consumer.
worker_operation() {
  COMPOSE_PROFILES=stack make --no-print-directory "$1" CONSUMER=webhooks WORKER_SERVICE=stack-worker-webhooks \
    > "$marks/rehearsal-$1.log" 2>&1 || { cat "$marks/rehearsal-$1.log"; fail "make $1 CONSUMER=webhooks in the rehearsal"; }
}

# Asks every five seconds until the condition holds, and sets took to the seconds since the given start; fails at the
# limit, saying what did not come, which alerts were firing then and which the local test receiver was last told fire.
await_condition() {
  limit=$1
  from=$2
  what=$3
  shift 3
  until "$@"; do
    if [ $(($(date +%s) - from)) -ge "$limit" ]; then
      then_firing=$(firing_now)
      then_told=$(told_firing)
      fail "the rehearsal: $what did not come within $limit s; firing then: ${then_firing:-none}; the receiver last told firing: ${then_told:-none}"
    fi
    sleep 5
  done
  took=$(($(date +%s) - from))
}

# The alerts a round names must fire, each within seven minutes of the fault, and reach the receiver.
fired() {
  round=$1
  start=$2
  shift 2
  for alert in "$@"; do
    await_condition 420 "$start" "$alert firing ($round)" firing "$alert"
    fire_after=$took
    await_condition 480 "$start" "the local receiver's notification of $alert firing ($round)" received "$alert" firing "$start"
    printf '%s|%s|%s|%s|%s\n' "$alert" "$(severity "$alert")" "$round" "$fire_after" "$took" >> "$table.fired"
    say "  rehearsal: $alert fired $fire_after s after the fault ($round), at the receiver after $took s"
  done
}

# Once a round's faults are removed, the alerts it named must resolve, each within ten minutes, and the receiver keep
# their resolution.
resolved_all() {
  removed=$1
  shift
  for alert in "$@"; do
    await_condition 600 "$removed" "$alert resolved" resolved "$alert"
    resolve_after=$took
    await_condition 660 "$removed" "the local receiver's notification of $alert resolved" received "$alert" resolved "$removed"
    printf '%s|%s|%s\n' "$alert" "$resolve_after" "$took" >> "$table.resolved"
    say "  rehearsal: $alert resolved $resolve_after s after the fault ended, at the receiver after $took s"
  done
}

load_value() {
  sed -n "s/^$1=//p" "$marks/rehearsal-load"
}

rm -f "$table" "$table.fired" "$table.resolved" "$marks/rehearsal-load" "$marks/rehearsal-done" \
  "$marks/rehearsal-surge" "$marks/rehearsal-stutter-done"
rehearsal_started=$(date +%s)
start_group stack-alerts "$alerts_runner"
await_mark rehearsal-load 900 "$alerts_runner"
account=$(load_value account)
say "  rehearsal: the load runs for an organization of its own; waiting for a start with no alert active"
await_condition 600 "$(date +%s)" "a start with no alert active" quiet
measure "the rehearsal's load running, no alert active"

# 1. Causes: the simulator stopped (the rail's mailbox goes unread), an invariant broken in the test database, the
# webhooks consumer's drill, and the topic of seals set to take no record as large as a seal's event: the worker seals
# the load's entries every ten seconds, Kafka refuses the next seal's event for its size, and its lane stops (ADR 137).
# With the simulator stopped no payment comes in: the drill refuses the load's payouts and batches. Every event is the
# product's own, with its fact, so the invariants hold again once the causes are removed.
start=$(date +%s)
$stack stop stack-simulator >/dev/null
psql_stack "UPDATE ledger.balances SET credits = credits + 1 WHERE account_id = '$account'" >/dev/null
worker_operation drill-on
kafka_tool /opt/kafka/bin/kafka-configs.sh --bootstrap-server kafka:9092 --alter --entity-type topics \
  --entity-name ledger.seals.v1 --add-config max.message.bytes=200 >/dev/null \
  || fail "the rehearsal could not make the topic of seals refuse a seal's event"
fired "the simulator stopped, an invariant broken, a consumer's drill, a lane stopped" "$start" \
  InvariantFailing ConsumerRefusingEvents OutboxLaneStopped ReconciliationNotRunning
say "  rehearsal: firing when the causes were removed: $(firing_now)"
removed=$(date +%s)
$stack up --detach --wait --no-deps --no-recreate stack-simulator >/dev/null
psql_stack "UPDATE ledger.balances SET credits = credits - 1 WHERE account_id = '$account'" >/dev/null
worker_operation drill-off
worker_operation reprocess-failed
# What ADR 137 has an operator do once the cause is known: the topic takes the broker's records again, and the lane's
# three columns are cleared.
kafka_tool /opt/kafka/bin/kafka-configs.sh --bootstrap-server kafka:9092 --alter --entity-type topics \
  --entity-name ledger.seals.v1 --delete-config max.message.bytes >/dev/null \
  || fail "the rehearsal could not give the topic of seals its limit back"
psql_stack "UPDATE common.outbox_lanes SET stopped_at = NULL, stopped_by_event = NULL, stopped_reason = NULL
            WHERE stopped_at IS NOT NULL" >/dev/null
resolved_all "$removed" InvariantFailing ConsumerRefusingEvents OutboxLaneStopped ReconciliationNotRunning
await_condition 900 "$removed" "no alert active after the causes" quiet
measure "the rehearsal: the causes removed, no alert active"

# 2. The three workers stopped: the consumers fall behind and the background work stops. Once they are back, the events
# they apply late spend the objective of delivery.
start=$(date +%s)
$stack stop stack-worker stack-worker-webhooks stack-worker-reconciliation >/dev/null
fired "the workers stopped" "$start" EventBacklogBudgetFastBurn EventBacklogBudgetSlowBurn \
  BackgroundWorkBudgetFastBurn BackgroundWorkBudgetSlowBurn SealsNotAdvancing
say "  rehearsal: firing when the workers came back: $(firing_now)"
removed=$(date +%s)
$stack up --detach --wait --no-deps --no-recreate stack-worker stack-worker-webhooks stack-worker-reconciliation >/dev/null
fired "the workers back with events waiting" "$removed" EventDeliveryBudgetFastBurn EventDeliveryBudgetSlowBurn
resolved_all "$removed" EventBacklogBudgetFastBurn EventBacklogBudgetSlowBurn BackgroundWorkBudgetFastBurn \
  BackgroundWorkBudgetSlowBurn SealsNotAdvancing EventDeliveryBudgetFastBurn EventDeliveryBudgetSlowBurn
await_condition 900 "$removed" "no alert active after the workers" quiet
measure "the rehearsal: the workers back and caught up, no alert active"

# 3. The database frozen under a surge of the load: more requests than connections wait, and fail when their wait for a
# connection ends.
touch "$marks/rehearsal-surge"
start=$(date +%s)
$stack pause stack-database >/dev/null
fired "the database frozen under a surge" "$start" DatabaseConnectionsExhausted MoneyAvailabilityBudgetFastBurn \
  MoneyAvailabilityBudgetSlowBurn
say "  rehearsal: firing when the database came back: $(firing_now)"
removed=$(date +%s)
$stack unpause stack-database >/dev/null
rm -f "$marks/rehearsal-surge"
resolved_all "$removed" DatabaseConnectionsExhausted MoneyAvailabilityBudgetFastBurn MoneyAvailabilityBudgetSlowBurn
await_condition 900 "$removed" "no alert active after the database" quiet
measure "the rehearsal: the database back after its freeze, no alert active"

# 4. The database stuttering: frozen for a second and a half, free for half a second, over and over. Operations succeed,
# late: each thread of the load waits through every pause on one operation, and does one or two at once in between.
# Docker pauses the container by its identifier, which takes a moment, where compose would take a second to start.
start=$(date +%s)
database=$($stack ps --quiet stack-database)
(
  while [ ! -f "$marks/rehearsal-stutter-done" ]; do
    docker pause "$database" >/dev/null
    sleep 1.5
    docker unpause "$database" >/dev/null
    sleep 0.5
  done
) &
stutter=$!
fired "the database stuttering" "$start" MoneyLatencyBudgetFastBurn MoneyLatencyBudgetSlowBurn
say "  rehearsal: firing when the database stopped stuttering: $(firing_now)"
touch "$marks/rehearsal-stutter-done"
wait "$stutter"
removed=$(date +%s)
resolved_all "$removed" MoneyLatencyBudgetFastBurn MoneyLatencyBudgetSlowBurn
await_condition 900 "$removed" "no alert active at the end" quiet

touch "$marks/rehearsal-done"
finish_group stack-alerts "$alerts_runner"
all_running "during the rehearsal of the alerts"
measure "the rehearsal done, before make invariants"
# The broken invariant was restored: make invariants passes over every organization of the stack. It runs a small JVM
# inside the worker's container, beside the worker that has just caught up with the load: a service the kernel stops
# for its memory then is named, with its exit code.
COMPOSE_PROFILES=stack make --no-print-directory invariants WORKER_SERVICE=stack-worker > "$marks/invariants-rehearsal.log" \
  || { cat "$marks/invariants-rehearsal.log"; all_running "while make invariants ran"; fail "make invariants after the rehearsal"; }
measure "after make invariants"

{
  echo "| Alert | Severity | Fault provoked | Fired after | At the receiver after | Resolved after | Resolution at the receiver after |"
  echo "|---|---|---|---|---|---|---|"
  while IFS='|' read -r alert level round fire receive; do
    resolution=$(grep "^$alert|" "$table.resolved" | head -n 1)
    printf '| %s | %s | %s | %s s | %s s | %s s | %s s |\n' "$alert" "$level" "$round" "$fire" "$receive" \
      "$(echo "$resolution" | cut -d'|' -f2)" "$(echo "$resolution" | cut -d'|' -f3)"
  done < "$table.fired"
} > "$table"
rm -f "$table.fired" "$table.resolved"
count=$(($(wc -l < "$table") - 2))
[ "$count" -eq "$(grep -c '^      - alert:' deploy/observability/rules/alerts.yaml)" ] \
  || fail "the rehearsal fired $count alerts, not every one of deploy/observability/rules/alerts.yaml"
sed 's/^/  /' "$table" >> "$summary"
say "  rehearsal of the alerts: each of the $count alerts fired with its fault, reached the local test receiver and resolved, in $(( $(date +%s) - rehearsal_started )) s; make invariants passed after it"
