#!/bin/sh
# The chaos experiments (docs/operations/chaos.md, ADR 266): with the product under a load through the local cluster's
# entrance, each takes a piece away and measures what the load's clients saw and how long the events took; then, with the
# load stopped, it checks that the money is whole, that every event Kafka confirmed is in it, and that each had one effect.
#   chaos.sh up                brings up the cluster the whole set needs, with this machine's sources: three nodes, three
#                              brokers, and the form of the changes of version, with their rehearsal's windows;
#   chaos.sh run <experiment>  runs one on the cluster that is up, of either form, where it has what the experiment takes
#                              away;
#   chaos.sh bite <bite>       takes away one of the two things that keep an event Kafka confirmed, runs the experiment
#                              that would notice, and passes only if it fails: replicas, the copies a write needs; acks,
#                              the confirmations the relay waits for, after which the cluster's data lacks events and it
#                              is only good to be destroyed;
#   chaos.sh all               from nothing to nothing: up, every experiment, both bites, down;
#   chaos.sh down              destroys the cluster.
# The experiments:
#   leader     the broker that leads a partition is killed, its followers frozen for a moment before (three brokers);
#   brokers    another broker is killed while the first comes back: for a while only one is up (three brokers);
#   relay      an instance of the API, whose relay sends the events to Kafka, is killed;
#   consumer   the worker that applies them is killed;
#   database   PostgreSQL is killed, and starts again from its log;
#   drain      a node is emptied in the middle of a change of version (three nodes, the changes of version's form).
# Each leaves everything it saw in target/chaos/<run>/<experiment>. CHAOS_RATE sets the load, in requests a second, and
# CHAOS_SECONDS how long it lasts, in the place of each experiment's own.
set -eu
cd "$(dirname "$0")/../.."
. deploy/cluster/env.sh

CHAOS_RUN=${CHAOS_RUN:-$(date -u +%Y%m%dT%H%M%SZ)}
CHAOS_RATE=${CHAOS_RATE:-40}
export CHAOS_RUN CHAOS_RATE
results=target/chaos
runner=payments-ledger-chaos
inspector=kafka-inspector
facts="ledger.movements.v1 ledger.holds.v1 ledger.payments.v1 ledger.payouts.v1 ledger.reconciliation.v1 ledger.seals.v1"
load_pid=""
watcher=""
frozen=""
cordoned=""
change=""
lowered=""
folder=""
broken=""
mkdir -p "$results"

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

# What happens in an experiment, with the millisecond it happened.
note() {
  echo "$(now) $*" >> "$folder/notes.txt"
  say "  $(date +%H:%M:%S) $*"
}

ns() {
  kubectl --namespace "$namespace" "$@"
}

sql() {
  ns exec -i postgresql-0 --container postgresql -- psql --quiet --username=ledger --dbname=ledger \
    --set=ON_ERROR_STOP=1 -At "$@"
}

. deploy/load/checks.sh

three() {
  [ "$TF_VAR_nodes" -eq 3 ]
}

blue_green() {
  ns get rollout.argoproj.io "$cluster-api" >/dev/null 2>&1
}

# --- the pods and their containers -----------------------------------------------------------------------------------

node_of() {
  ns get pod "$1" --output go-template='{{.spec.nodeName}}'
}

# The identifier of a pod's running container, as its node's runtime knows it: <node> <pod> <container>.
container_of() {
  docker exec "$1" crictl ps --quiet --state running --name "^$3\$" --label "io.kubernetes.pod.name=$2" \
    --label "io.kubernetes.pod.namespace=$namespace" | head -n 1
}

# Kills a pod's container at once, as the kernel would; its kubelet starts another: <pod> <container>. Its identifier in
# killed.
kill_container() {
  at=$(node_of "$1")
  killed=$(container_of "$at" "$1" "$2")
  [ -n "$killed" ] || fail "the pod $1 runs no container $2"
  docker exec "$at" kill -KILL "$(docker exec "$at" crictl inspect --output go-template --template '{{.info.pid}}' "$killed")"
}

# Waits until a pod's container runs again after the one killed: <pod> <container> <identifier killed>.
restarted() {
  at=$(node_of "$1")
  deadline=$(($(date +%s) + 120))
  while :; do
    id=$(container_of "$at" "$1" "$2")
    [ -z "$id" ] || [ "$id" = "$3" ] || return 0
    [ "$(date +%s)" -lt "$deadline" ] || fail "the pod $1 did not start its container $2 again within two minutes"
    sleep 0.2
  done
}

# Freezes every process of a pod's container where it is, until thaw: <pod> <container>.
freeze() {
  at=$(node_of "$1")
  id=$(container_of "$at" "$1" "$2")
  docker exec "$at" ctr --namespace k8s.io task pause "$id"
  frozen="$frozen $at/$id"
}

thaw() {
  for held in $frozen; do
    docker exec "${held%%/*}" ctr --namespace k8s.io task resume "${held#*/}" >/dev/null 2>&1 || true
  done
  frozen=""
}

ready_pods() {
  ns get pods --selector "app.kubernetes.io/component=$1" --field-selector status.phase=Running --output go-template='{{range .items}}{{$ready := false}}{{range .status.conditions}}{{if and (eq .type "Ready") (eq .status "True")}}{{$ready = true}}{{end}}{{end}}{{if $ready}}{{.metadata.name}}{{"\n"}}{{end}}{{end}}'
}

# The product's pods and Kafka's, every one of them ready, before an experiment: what the one before took away is back.
settled() {
  sh deploy/cluster/wait.sh ready 600 >/dev/null
  if three; then ns wait --for=condition=Ready pod --selector strimzi.io/cluster=ledger --timeout=300s >/dev/null; fi
}

# --- Kafka, read from a pod of its own ---------------------------------------------------------------------------------

inspector_up() {
  if ns get pod "$inspector" >/dev/null 2>&1; then
    ns wait --for=condition=Ready "pod/$inspector" --timeout=120s >/dev/null
    return 0
  fi
  if three; then
    image=$(pinned strimzi-kafka) user=1001
    place='  nodeSelector: {node-role.kubernetes.io/control-plane: ""}'
    secrets='    - {name: user, secret: {secretName: ledger-inspector}}
    - {name: authority, secret: {secretName: ledger-cluster-ca-cert}}'
    mounts='        - {name: user, mountPath: /kafka/user, readOnly: true}
        - {name: authority, mountPath: /kafka/authority, readOnly: true}'
    settings='printf "security.protocol=SASL_SSL\nsasl.mechanism=SCRAM-SHA-512\nsasl.jaas.config=org.apache.kafka.common.security.scram.ScramLoginModule required username=\"ledger-inspector\" password=\"%s\";\nssl.truststore.type=PEM\nssl.truststore.location=/kafka/authority/ca.crt\n" "$(cat /kafka/user/password)" > /tmp/client.properties'
  else
    image=$(pinned kafka) user=1000 place="" secrets="" mounts="" settings=': > /tmp/client.properties'
  fi
  ns apply --filename - >/dev/null <<EOF
apiVersion: v1
kind: Pod
metadata:
  name: $inspector
  labels: {app.kubernetes.io/name: kafka-inspector}
spec:
  automountServiceAccountToken: false
  enableServiceLinks: false
  terminationGracePeriodSeconds: 1
$place
  securityContext: {runAsNonRoot: true, runAsUser: $user, runAsGroup: $user, fsGroup: $user, seccompProfile: {type: RuntimeDefault}}
  containers:
    - name: kafka
      image: ${image%@*}
      imagePullPolicy: Never
      command: [sh, -c]
      args:
        - 'umask 077; $settings; exec sleep infinity'
      env:
        - {name: KAFKA_HEAP_OPTS, value: -Xmx192m}
        - {name: LOG_DIR, value: /tmp}
      resources: {requests: {cpu: 50m, memory: 384Mi}, limits: {cpu: "1", memory: 384Mi}}
      securityContext: {allowPrivilegeEscalation: false, readOnlyRootFilesystem: true, capabilities: {drop: [ALL]}}
      volumeMounts:
        - {name: tmp, mountPath: /tmp}
$mounts
  volumes:
    - {name: tmp, emptyDir: {medium: Memory, sizeLimit: 32Mi}}
$secrets
EOF
  ns wait --for=condition=Ready "pod/$inspector" --timeout=180s >/dev/null
}

# A program of Kafka's, in the inspector: <program> <arguments>...
kafka() {
  if three; then bootstrap=ledger-kafka-bootstrap:9093; else bootstrap=kafka:9092; fi
  program=$1
  shift
  ns exec "$inspector" -- "/opt/kafka/bin/$program" --bootstrap-server "$bootstrap" "$@"
}

# The broker that leads a partition of a topic: <topic> <partition>.
leader_of() {
  kafka kafka-topics.sh --command-config /tmp/client.properties --describe --topic "$1" \
    | sed -n "s/.*Partition: $2[[:space:]].*Leader: \([0-9]*\).*/\1/p" | head -n 1
}

# Every record of the facts' topics, by its event: how many Kafka holds, of how many events, how many it had confirmed that
# it does not hold, and each event it holds more than once, with how many times. Its reader ends when nothing more comes, and
# then says how many records it read.
kafka_holds() {
  topics=$(echo "$facts" | sed 's/\./\\./g; s/ /|/g')
  sql -c "SELECT event_id FROM common.outbox WHERE published_at IS NOT NULL" | LC_ALL=C sort > "$folder/confirmed.txt"
  kafka kafka-console-consumer.sh --consumer.config /tmp/client.properties --include "$topics" --from-beginning \
    --timeout-ms 15000 --group "inspector-$(now)" --consumer-property enable.auto.commit=false 2>"$folder/kafka-reader.log" \
    | sed -n 's/^{"id":"\([0-9a-f-]*\)".*/\1/p' | LC_ALL=C sort > "$folder/kafka.txt"
  if ! grep -q '^Processed a total of [1-9]' "$folder/kafka-reader.log"; then
    broken="$broken; Kafka could not be read (see $folder/kafka-reader.log)"
    : > "$folder/confirmed.txt"
  fi
  LC_ALL=C sort -u "$folder/kafka.txt" | LC_ALL=C comm -13 - "$folder/confirmed.txt" > "$folder/lost.txt"
  printf '{"records": %d, "distinct": %d, "lost": %d}\n' "$(wc -l < "$folder/kafka.txt")" \
    "$(LC_ALL=C sort -u "$folder/kafka.txt" | wc -l)" "$(wc -l < "$folder/lost.txt")" > "$folder/kafka.json"
  LC_ALL=C uniq -cd "$folder/kafka.txt" | awk '{ print $2 "," $1 }' > "$folder/repeated.csv"
  rm -f "$folder/kafka.txt" "$folder/confirmed.txt"
}

# --- the load ------------------------------------------------------------------------------------------------------

# The organizations the load moves money between, made once in each cluster's life. Their tokens are in the file, which
# stays with the cluster's.
ledger_file() {
  echo "$CLUSTER_DIR/chaos-ledger-$(docker inspect --format '{{slice .Id 0 12}}' "$node").json"
}

# k6, through the entrance, in the background, for so many seconds: <seconds> [variable=value...]. A client asks again up
# to eight times, with the same key, when it does not know what became of what it asked.
load() {
  seconds=$1
  shift
  inside=/results/${folder#"$results"/}
  ledger=$(ledger_file)
  if [ -f "$ledger" ]; then
    set -- "$@" --env LOAD_LEDGER=/ledger.json --volume "$ledger:/ledger.json:ro"
  fi
  docker rm --force "$runner" >/dev/null 2>&1 || true
  one_off --name "$runner" --user "$(id -u):$(id -g)" --tmpfs /tmp:size=16m --memory 1g --memory-swap 1g \
    --env HOME=/tmp --env K6_NO_USAGE_REPORT=true --env K6_CSV_TIME_FORMAT=unix_milli --env SSL_CERT_FILE=/authority.crt \
    --env LEDGER_API="$(entrance_url)" --env LEDGER_SIMULATOR="$(entrance_url)/simulator" \
    --env LOAD_SUMMARY="$inside/k6.json" --env LOAD_RATE="$CHAOS_RATE" --env LOAD_DURATION="${seconds}s" \
    --env LOAD_CUSTOMERS=40 --env LOAD_RETRIES=8 --env LOAD_TIMEOUT=10s --env LOAD_PATIENCE=15 "$@" \
    --volume "$PWD/deploy/load:/load:ro" --volume "$PWD/$results:/results" \
    --volume "$CLUSTER_DIR/authority.crt:/authority.crt:ro" \
    "$(pinned load)" run --quiet --out "csv=$inside/raw.csv.gz" /load/sustained.js > "$folder/k6.log" 2>&1 &
  load_pid=$!
}

finish_load() {
  status=0
  wait "$load_pid" || status=$?
  load_pid=""
  # 99: a threshold broke, as it may under a fault; 105: the experiment stopped it.
  case "$status" in
    0 | 99 | 105) ;;
    *)
      tail -n 20 "$folder/k6.log" >&2
      fail "the load ended with $status (see $folder/k6.log)"
      ;;
  esac
}

prepare() {
  [ ! -f "$(ledger_file)" ] || return 0
  say "The organizations the load moves money between:"
  folder=$results/prepare
  rm -rf "$folder"
  mkdir -p "$folder"
  load 10 --env "LOAD_RUN=chaos-$(now)"
  finish_load
  # Not in the results, which are kept: it holds their tokens.
  (umask 077 && cp "$folder/k6.json" "$(ledger_file)")
  rm -rf "$folder"
}

# Waits until that many seconds after the load began.
at_second() {
  left=$(((began + $1 * 1000 - $(now) + 999) / 1000))
  [ "$left" -le 0 ] || sleep "$left"
}

# --- the experiments ---------------------------------------------------------------------------------------------------

leader() {
  at_second 15
  target=$(leader_of ledger.movements.v1 0)
  [ -n "$target" ] || fail "Kafka did not say which broker leads the first partition of ledger.movements.v1"
  fault=$(now)
  for broker in 0 1 2; do
    if [ "$broker" != "$target" ]; then freeze "ledger-brokers-$broker" kafka; fi
  done
  note "broker $target leads the first partition of ledger.movements.v1; the two others, which copy it, are frozen"
  sleep 2.5
  kill_container "ledger-brokers-$target" kafka
  note "broker $target killed"
  sleep 0.5
  thaw
  note "the others go on"
}

brokers() {
  at_second 15
  first=$(leader_of ledger.movements.v1 0)
  second=$(((first + 1) % 3))
  fault=$(now)
  kill_container "ledger-brokers-$first" kafka
  note "broker $first killed"
  restarted "ledger-brokers-$first" kafka "$killed"
  freeze "ledger-brokers-$first" kafka
  note "broker $first is coming back, and is held there"
  kill_container "ledger-brokers-$second" kafka
  one_broker=$(now)
  note "broker $second killed while the first comes back: one broker left"
  restarted "ledger-brokers-$second" kafka "$killed"
  freeze "ledger-brokers-$second" kafka
  note "broker $second is held too"
  at_second $(((one_broker - began) / 1000 + 25))
  released=$(now)
  thaw
  note "both go on coming back"
}

relay() {
  at_second 15
  pod=$(ready_pods api | head -n 1)
  fault=$(now)
  kill_container "$pod" api
  note "the API's pod $pod killed, with its relay"
}

consumer() {
  at_second 15
  # Of the workers that apply the movements, when they are split, the first.
  pod=$(sh deploy/cluster/operate.sh pods movements-projection | head -n 1)
  fault=$(now)
  kill_container "$pod" worker
  note "the worker's pod $pod killed"
}

database() {
  at_second 15
  fault=$(now)
  kill_container postgresql-0 postgresql
  note "PostgreSQL killed"
}

# The node to empty: one that is not the control plane's and runs the API, better without the test traffic of the change's
# analysis, whose end would undo the change by itself.
emptied() {
  checks=$(ns get pods --selector app.kubernetes.io/component=version-checks --field-selector status.phase=Running \
    --output go-template='{{range .items}}{{.spec.nodeName}}{{"\n"}}{{end}}')
  candidates=$(ns get pods --selector app.kubernetes.io/component=api --field-selector status.phase=Running \
    --output go-template='{{range .items}}{{.spec.nodeName}}{{"\n"}}{{end}}' | grep -vx "$node" | sort | uniq -c | sort -rn \
    | awk '{ print $2 }')
  chosen=$(printf '%s\n' "$candidates" | grep -vx "${checks:-none}" | head -n 1)
  [ -n "$chosen" ] || chosen=$(printf '%s\n' "$candidates" | head -n 1)
  [ -n "$chosen" ] || chosen=$(kubectl get nodes --output go-template='{{range .items}}{{.metadata.name}}{{"\n"}}{{end}}' \
    | grep -vx "$node" | head -n 1)
  echo "$chosen"
}

# The version the change goes to: the rehearsal's plain one (deploy/test/versions), this machine's API with the rehearsal's
# agent; or, when the cluster serves it already, this machine's images.
plain_version() {
  LEDGER_REHEARSAL_CASE=plain LEDGER_REHEARSAL_FAULT=none LEDGER_REHEARSAL_REVISION=chaos \
    docker compose --profile rehearsal build --quiet rehearsal-version
  for image in worker simulator web; do docker tag "payments-ledger-$image:latest" "payments-ledger-$image:rehearsal-plain"; done
  terraform_init
  if [ "$(CLUSTER_IMAGES=rehearsal-plain sh deploy/cluster/cluster.sh tag)" = "$(terraform output -raw images_tag)" ]; then
    echo latest
  else
    echo rehearsal-plain
  fi
}

drain() {
  at_second 10
  rm -f "$CLUSTER_DIR/versions/last-change.txt"
  CLUSTER_IMAGES=$images sh deploy/cluster/versions.sh change > "$folder/change.txt" 2>&1 &
  change=$!
  note "a change of version begins, to the images $images"
  deadline=$(($(date +%s) + 420))
  until grep -qs ' before Running' "$CLUSTER_DIR/versions/last-change.txt"; do
    kill -0 "$change" 2>/dev/null || fail "the change of version ended before its analysis began (see $folder/change.txt)"
    [ "$(date +%s)" -lt "$deadline" ] || fail "the change of version's analysis did not begin within seven minutes"
    sleep 1
  done
  target=$(emptied)
  note "the new version is up beside the one that serves, and is analyzed; the node $target, which runs the API, is emptied"
  fault=$(now)
  cordoned=$target
  if ! kubectl drain "$target" --ignore-daemonsets --delete-emptydir-data --timeout=300s > "$folder/drain.txt" 2>&1; then
    tail -n 5 "$folder/drain.txt" >&2
    fail "the node $target could not be emptied (see $folder/drain.txt)"
  fi
  released=$(now)
  kubectl uncordon "$target" >/dev/null
  cordoned=""
  note "the node was empty in $(((released - fault) / 1000)) s; it takes pods again"
  change_status=0
  wait "$change" || change_status=$?
  change=""
  case "$change_status" in
    0) note "the change of version held: the new version serves" ;;
    1) note "the change of version was undone by its analysis: the version before serves" ;;
    *) note "the change of version could not go on ($change_status)"; broken="$broken; the change of version could not go on (see $folder/change.txt)" ;;
  esac
  # The load goes on for a while after the change, then it is stopped.
  at_second $((($(now) - began) / 1000 + 15))
  docker kill --signal INT "$runner" >/dev/null
}

# --- one experiment, from the load to the checks ------------------------------------------------------------------------

# The organizations' own lines, and the product's invariants, once every event has been applied, or will not be.
checks() {
  if [ -n "$caught_up" ]; then patience=180; else patience=0; fi
  found=$(checked sql "$began" "$folder/checks.txt" "$patience")
  [ -z "$found" ] || broken="$broken; the ledger's checks: $found"
  deadline=$(($(date +%s) + 180))
  while :; do
    make --no-print-directory invariants ON=cluster > "$folder/invariants.json" 2>&1 || true
    case "$(cat "$folder/invariants.json")" in
      *'"ok":true'*'"rulesNotEvaluable":0,'*'"organizationsBusy":0,'*) return 0 ;;
      *'"outcome":"busy"'*) ;; # still being evaluated elsewhere: asked again, as a rule not evaluable yet
      *'"ok":false'*)
        broken="$broken; an invariant fails (see $folder/invariants.json)"
        return 0
        ;;
    esac
    if [ "$(date +%s)" -ge "$deadline" ]; then
      broken="$broken; the invariants could not be evaluated within three minutes (see $folder/invariants.json)"
      return 0
    fi
    sleep 5
  done
}

prometheus() {
  kubectl --namespace observability exec deploy/observability -- curl --silent --fail --get \
    http://127.0.0.1:9090/api/v1/query --data-urlencode "query=$1" --data-urlencode "time=$(date +%s)"
}

# How long each experiment's load lasts, and what it expects.
seconds_of() {
  case "$1" in
    leader | database) echo 75 ;;
    brokers) echo 100 ;;
    relay | consumer) echo 60 ;;
    drain) echo 900 ;;
  esac
}

hypothesis_of() {
  case "$1" in
    leader) echo "killing the broker that leads a partition stops no operation and loses no event Kafka confirmed" ;;
    brokers) echo "with one broker of three, operations go on and no event is confirmed; all are, once a second broker is back" ;;
    relay) echo "killing an instance of the API fails only what it was answering, and its events are sent by the others" ;;
    consumer) echo "killing the worker delays its events until it is back, and none is applied twice" ;;
    database) echo "killing the database fails operations until it is back, and no client's retry moves its money twice" ;;
    drain) echo "emptying a node in the middle of a change of version leaves the service serving, and the change ends by itself" ;;
  esac
}

# One experiment, and what became of it: <experiment> [the name of its folder]. What broke, in broken.
experiment() {
  name=$1
  hypothesis=$(hypothesis_of "$name")
  case "$name" in
    leader | brokers) three || fail "$name needs a Kafka of three brokers (make chaos-up, or CLUSTER_NODES=3)" ;;
    drain) { three && blue_green; } || fail "drain needs three nodes and the form of the changes of version (make chaos-up)" ;;
  esac
  broken=""
  fault="" one_broker="" released="" change_status=""
  settled
  prepare
  inspector_up
  if [ "$name" = drain ]; then images=$(plain_version); fi
  folder=$results/$CHAOS_RUN/${2:-$name}
  rm -rf "$folder"
  mkdir -p "$folder"
  say "${2:-$name}: $hypothesis"
  sh deploy/load/machine.sh > "$folder/machine.json"
  docker ps --no-trunc --filter "label=io.x-k8s.kind.cluster=$cluster" --format '{{.ID}} {{.Names}}' | while read -r id container; do
    for group in "/sys/fs/cgroup/system.slice/docker-$id.scope" "/sys/fs/cgroup/docker/$id"; do
      if [ -d "$group" ]; then echo "$container $group"; break; fi
    done
  done > "$folder/groups.txt"
  sh deploy/load/watch.sh "$folder/groups.txt" "$folder/nodes.csv" &
  watcher=$!
  began=$(now)
  # Its keys are its own, also when the same experiment runs again on the same cluster.
  load_run=$CHAOS_RUN-${2:-$name}-$began
  load "${CHAOS_SECONDS:-$(seconds_of "$name")}" --env "LOAD_RUN=$load_run"
  "$name"
  finish_load
  ended=$(now)
  kill "$watcher" 2>/dev/null || true
  watcher=""
  # k6's own summary holds the tokens of the load's organizations, and nothing reads it.
  rm -f "$folder/k6.json"
  # Every event applied, once the load is over, within three minutes.
  caught_up=""
  deadline=$(($(date +%s) + 180))
  until [ "$(sql --set=since="$began" < deploy/load/waiting.sql 2>/dev/null)" = 0 ]; do
    if [ "$(date +%s)" -ge "$deadline" ]; then
      broken="$broken; events still wait three minutes after the load"
      break
    fi
    sleep 1
  done
  [ -n "$broken" ] || caught_up=$(now)
  checks
  kafka_holds
  # The operations of the load that the ledger has: the answer to each key is kept in the transaction that moves its money.
  kept=$(sql --set=run="$load_run" << 'EOF'
SELECT count(*) FROM common.idempotency_keys WHERE starts_with(idempotency_key, :'run' || ':') AND status_code < 300;
EOF
)
  sql --set=since="$began" > "$folder/events.csv" << 'EOF'
COPY (SELECT o.event_id, o.topic, round(extract(epoch FROM o.occurred_at) * 1000), round(extract(epoch FROM o.published_at) * 1000),
             i.consumer, round(extract(epoch FROM i.processed_at) * 1000)
      FROM common.outbox o LEFT JOIN common.inbox i ON i.event_id = o.event_id
      WHERE o.occurred_at >= to_timestamp(:since / 1000.0)
      ORDER BY o.position) TO STDOUT WITH (FORMAT csv);
EOF
  window=$((($(now) - began) / 1000 + 60))
  prometheus "ledger_events_consumed_total{outcome=\"duplicate\"}[${window}s]" > "$folder/duplicates.json" 2>/dev/null \
    || rm -f "$folder/duplicates.json"
  if three; then kafka_image=strimzi-kafka; else kafka_image=kafka; fi
  kafka_version=$(pinned "$kafka_image" | sed 's/@.*//; s/.*://')
  # Each note as ["<milliseconds>", "<what>"], none of which holds a double quote.
  notes=$(awk '{ at = $1; sub(/^[0-9]+ /, ""); printf "%s[\"%s\", \"%s\"]", (NR > 1 ? ", " : ""), at, $0 }' "$folder/notes.txt")
  extra=""
  [ -z "$one_broker" ] || extra="$extra \"oneBroker\": $one_broker,"
  [ -z "$released" ] || extra="$extra \"released\": $released,"
  [ -z "$change_status" ] || extra="$extra \"changeStatus\": $change_status,"
  cat > "$folder/run.json" << EOF
{"run": "$CHAOS_RUN", "experiment": "${2:-$name}", "hypothesis": "$hypothesis", "rate": $CHAOS_RATE, "nodes": $TF_VAR_nodes,
 "kafka": "$kafka_version", "began": $began, "fault": ${fault:-null},$extra "ended": $ended,
 "caughtUp": ${caught_up:-null}, "kept": $kept, "notes": [$notes], "checks": "${broken#; }"}
EOF
  figures=0
  one_off --user "$(id -u):$(id -g)" --tmpfs /tmp:size=16m --memory 1g --memory-swap 1g \
    --volume "$PWD/deploy/chaos:/chaos:ro" --volume "$PWD/deploy/load:/load:ro" --volume "$PWD/$results:/results" \
    "$(pinned node)" node /chaos/figures.mjs "/results/$CHAOS_RUN/${2:-$name}" > "$folder/said.txt" || figures=$?
  cat "$folder/said.txt"
  case "$figures" in
    0) ;;
    3) broken="$broken; $(sed -n 's/^  BROKEN //p' "$folder/said.txt" | paste -sd, -)" ;;
    *) broken="$broken; the figures could not be read" ;;
  esac
  broken=${broken#; }
  if [ -z "$broken" ]; then
    say "  kept: what the clients were answered is in the ledger, which balances; the projection matches it, every invariant holds, every event Kafka confirmed is in it, and each had one effect"
  else
    say "  broken: $broken"
  fi
}

# --- the bites ---------------------------------------------------------------------------------------------------------

# The topics' smallest number of copies a write needs, set on each.
copies() {
  for topic in $facts; do
    kafka kafka-configs.sh --command-config /tmp/client.properties --alter --entity-type topics --entity-name "$topic" \
      --add-config "min.insync.replicas=$1" > "$results/configs.txt" 2>&1 || return 1
  done
}

bite_replicas() {
  three || fail "this bite needs a Kafka of three brokers (make chaos-up)"
  inspector_up
  # The inspector's user may change the topics' settings, for this bite alone.
  ns patch kafkausers.kafka.strimzi.io ledger-inspector --type json --patch \
    '[{"op": "add", "path": "/spec/authorization/acls/-", "value": {"resource": {"type": "topic", "name": "ledger.", "patternType": "prefix"}, "operations": ["AlterConfigs"]}}]' >/dev/null
  deadline=$(($(date +%s) + 120))
  lowered=yes
  until copies 1; do
    [ "$(date +%s)" -lt "$deadline" ] || { cat "$results/configs.txt" >&2; fail "the topics' settings could not be changed"; }
    sleep 2
  done
  say "The bite: each topic asks for one copy of a write instead of two"
  experiment brokers bite-replicas
  copies 2 || fail "the topics' settings could not be put back: $(cat "$results/configs.txt")"
  lowered=""
  last=$(($(ns get kafkausers.kafka.strimzi.io ledger-inspector --output go-template='{{len .spec.authorization.acls}}') - 1))
  ns patch kafkausers.kafka.strimzi.io ledger-inspector --type json \
    --patch "[{\"op\": \"remove\", \"path\": \"/spec/authorization/acls/$last\"}]" >/dev/null
  bitten replicas "confirmed with only one broker up"
}

bite_acks() {
  three || fail "this bite needs a Kafka of three brokers (make chaos-up)"
  blue_green || fail "this bite changes the API's version, which needs the form of the changes of version (make chaos-up)"
  LEDGER_REHEARSAL_CASE=acks LEDGER_REHEARSAL_FAULT=acks LEDGER_REHEARSAL_REVISION=chaos-acks \
    docker compose --profile rehearsal build --quiet rehearsal-version
  for image in worker simulator web; do docker tag "payments-ledger-$image:latest" "payments-ledger-$image:rehearsal-acks"; done
  say "The bite: the API's relay asks Kafka to confirm an event as soon as one broker has it, and changes to it"
  CLUSTER_IMAGES=rehearsal-acks sh deploy/cluster/versions.sh change || fail "the change to the bite's version did not hold"
  experiment leader bite-acks
  say "  this cluster's data lacks events from now on: make chaos-down"
  bitten acks "Kafka had confirmed are not in it"
}

# A bite passes when the experiment broke what it was meant to break: <bite> <what its failure says>.
bitten() {
  case "$broken" in
    *"$2"*) say "The bite $1: the experiment failed as it should: $broken" ;;
    "") fail "the bite $1 went unnoticed: the experiment kept everything" ;;
    *) fail "the bite $1 broke something else: $broken" ;;
  esac
}

# The versions the experiments built, removed from this machine: the API's image, and the other services' tags.
remove_versions() {
  for name in plain acks; do
    for image in api worker simulator web; do
      if docker image inspect "payments-ledger-$image:rehearsal-$name" >/dev/null 2>&1; then
        docker image rm "payments-ledger-$image:rehearsal-$name" >/dev/null
      fi
    done
  done
}

# The cluster destroyed, and what the experiments left on this machine but their results.
down() {
  sh deploy/cluster/down.sh
  remove_versions
  rm -f "$CLUSTER_DIR"/chaos-ledger-*.json
}

cleanup() {
  status=$?
  trap - EXIT INT TERM
  thaw
  [ -z "$watcher" ] || kill "$watcher" 2>/dev/null || true
  [ -z "$load_pid" ] || docker rm --force "$runner" >/dev/null 2>&1 || true
  [ -z "$cordoned" ] || kubectl uncordon "$cordoned" >/dev/null 2>&1 || true
  [ -z "$lowered" ] || copies 2 || say "  the topics still ask for one copy of a write: make chaos-down" >&2
  if [ -n "$change" ] && kill -0 "$change" 2>/dev/null; then
    say "  waiting for the change of version that is under way to end" >&2
    wait "$change" || true
  fi
  exit "$status"
}

case "${1:-}" in
  up)
    docker compose build --quiet api worker simulator web
    CLUSTER_NODES=3 CLUSTER_BLUE_GREEN=on CLUSTER_ANALYSIS=rehearsal make --no-print-directory cluster-up
    ;;
  down) down ;;
  run)
    require_tools
    cluster_exists || { echo "The local cluster is not up: make chaos-up, or make cluster-up." >&2; exit 1; }
    trap cleanup EXIT
    trap 'exit 130' INT
    trap 'exit 143' TERM
    case "${2:-}" in
      leader | brokers | relay | consumer | database | drain) experiment "$2" ;;
      *) echo "An experiment is leader, brokers, relay, consumer, database or drain, not ${2:-nothing}." >&2; exit 2 ;;
    esac
    [ -z "$broken" ] || fail "$2: $broken"
    ;;
  bite)
    require_tools
    cluster_exists || { echo "The local cluster is not up: make chaos-up." >&2; exit 1; }
    trap cleanup EXIT
    trap 'exit 130' INT
    trap 'exit 143' TERM
    case "${2:-}" in
      replicas) bite_replicas ;;
      acks) bite_acks ;;
      *) echo "A bite is replicas or acks, not ${2:-nothing}." >&2; exit 2 ;;
    esac
    ;;
  all)
    if cluster_exists; then
      echo "The local cluster is up, and make chaos begins and ends with none: make cluster-down first." >&2
      exit 1
    fi
    started=$(date +%s)
    trap 'status=$?; trap - EXIT INT TERM; sh deploy/chaos/chaos.sh down || status=1; exit "$status"' EXIT
    trap 'exit 130' INT
    trap 'exit 143' TERM
    sh deploy/chaos/chaos.sh up
    failed=""
    for each in leader brokers relay consumer database drain; do
      sh deploy/chaos/chaos.sh run "$each" || failed="$failed $each"
    done
    for each in replicas acks; do
      sh deploy/chaos/chaos.sh bite "$each" || failed="$failed bite-$each"
    done
    took="$(( $(date +%s) - started )) s: $results/$CHAOS_RUN"
    [ -z "$failed" ] || fail "the chaos's whole set took $took; what failed:$failed"
    say "The chaos's whole set passed in $took"
    ;;
  *)
    echo "usage: chaos.sh up | run <leader|brokers|relay|consumer|database|drain> | bite <replicas|acks> | all | down" >&2
    exit 2
    ;;
esac
