#!/bin/sh
# make test-versions (docs/testing.md, ADR 233): the rehearsal of the changes of version on the local cluster in the
# blue-green form (ADR 225 to 234), with the rehearsal's short windows of the analyses (ADR 228) and a steady load of
# operations that move money through the entrance from before the first change to after the last (the alerts'
# rehearsal's load, AlertRehearsalLoadTest, ADR 213). From nothing to nothing, as the CI runs it: it builds the images as
# make up does and the rehearsal's versions (deploy/test/versions), brings the cluster up, loads the demo, starts the
# load, checks who may ask the observability's Prometheus, and changes the version once per case, each case with its
# checks; then it destroys everything. The cases, in the order VERSIONS_CASES names (a b c by default):
#   a  a good version with a migration of its own that only widens the schema (expand.sql). The API switches first, and
#      a screen of the panel opened before the change goes on working through the panel of the version before against
#      the new API (ADR 231); then the others switch. Its checks: the change held; no operation of the load failed
#      during it; the version before answered the entrance on the new schema while both lived; and, with the load
#      paused, every invariant holds and no event was lost or applied twice, whichever version's worker consumed it.
#   b  a version that breaks an indicator from birth: each write a second late. Its checks: the change was undone by the
#      analysis before, which names the indicator; the broken version never answered a request of the entrance, by what
#      each version recorded; no operation of the load failed; what the broken version's worker did with the events it
#      took while it lived (ADR 230); the invariants and the events, as in a.
#   c  a version that breaks an indicator only once it serves: each write through the entrance answered 503. Its checks:
#      the analysis after saw it and the traffic went back by itself, in how long; how many operations failed meanwhile,
#      and none after; the invariants and the events, as in a.
# Between the cases the load pauses: once nothing it sent is on its way, every event has been consumed and the
# invariants are evaluated on a ledger that stands still, it goes on.
#   VERSIONS_CASE=a|b|c   one case on the cluster that is up (make cluster-up CLUSTER_BLUE_GREEN=on
#                         CLUSTER_ANALYSIS=rehearsal), with a load of its own, and the cluster left as it was: the
#                         version that served, serving, with the repository's chart, and the case's migration taken back
#                         out of the cluster's database.
#   VERSIONS_BITE=<bite>  one case on the cluster that is up, with one of the rehearsal's defenses taken away, left as it
#                         was the same way; it passes only when the check that defense keeps fails (the bites change a
#                         copy of the chart in CLUSTER_DIR, never the chart, or build a version of their own):
#                           no-before    no analysis before: case b, whose check that the broken version never
#                                        answered the entrance fails;
#                           no-after     no analysis after: case c, whose check that the traffic went back fails;
#                           always-true  the latency of the operations that move money measured as 0 always: case b,
#                                        whose check that the broken version never answered the entrance fails;
#                           migration    a migration that renames a column the version before writes (contract.sql):
#                                        case a, whose check that the version before kept answering on the new schema
#                                        fails.
#   VERSIONS_HALFWAY=<what>  a change that cannot go on, on the cluster that is up, left as it was the same way: the
#                         change ends with 2, says what happened and how to go on, and the version before serves as it
#                         did:
#                           migration    its migration fails (broken.sql): Terraform cannot apply it, and the schema is
#                                        left as it was;
#                           controller   Argo Rollouts' controller is away: nothing takes the change;
#                           image        one of its images is missing from this machine: nothing changes.
#   sh deploy/test/versions.sh check <check>...   some of the checks that need no change, against the cluster that is up.
# The reports go to backend/tests/target/versions, the summary to backend/tests/target/versions-summary.txt.
set -u
cd "$(dirname "$0")/../.."
CLUSTER_BLUE_GREEN=on
CLUSTER_ANALYSIS=rehearsal
export CLUSTER_BLUE_GREEN CLUSTER_ANALYSIS
. deploy/cluster/env.sh

LEDGER_TEST_USER=${LEDGER_TEST_USER:-$(id -u):$(id -g)}
export LEDGER_TEST_USER
reports=$PWD/backend/tests/target/versions
summary=$PWD/backend/tests/target/versions-summary.txt
marks=$reports/load
change_log=$CLUSTER_DIR/versions/last-change.txt
# The panel's session of the check of ADR 231, apart from the reports, which the CI keeps.
session=$CLUSTER_DIR/versions/panel
observability=observability
loader=$cluster-versions-load
maven_cache=${LEDGER_MAVEN_CACHE:-payments-ledger_maven-repository}
revision=${LEDGER_REVISION:-unknown}
failed=""
collected=""
cases=${VERSIONS_CASES:-a b c}

say() {
  printf '%s\n' "$*" | tee -a "$summary"
}

ns() {
  kubectl --namespace "$namespace" "$@"
}

psql_cluster() {
  ns exec -i postgresql-0 --container postgresql -- psql --quiet --username=ledger --dbname=ledger -At "$@"
}

# Runs a check with -e, its output into its report, its last line into the summary, with how long it took. Its own
# variables are named check_*: the shell's are all global, and the cases' must survive it.
check() {
  check_name=$1
  shift
  check_began=$(date +%s)
  (set -e; "$@") > "$reports/$check_name.log" 2>&1
  check_status=$?
  check_took=$(($(date +%s) - check_began))
  if [ "$check_status" -eq 0 ]; then
    say "  $check_name: passed in $check_took s. $(tail -n 1 "$reports/$check_name.log")"
  else
    say "  $check_name: FAILED in $check_took s:"
    tail -n 15 "$reports/$check_name.log" | sed 's/^/      /' | tee -a "$summary"
    failed="$failed $check_name"
  fi
}

# --- the versions -------------------------------------------------------------------------------------------------

# The repository's last migration of the ledger's database, which a rehearsal's version's migration follows.
last_migration() {
  git ls-files 'backend/**/db/migration/V*.sql' | sed 's#.*/V\([0-9]*\)__.*#\1#' | sort -n | tail -n 1
}

# A rehearsal's version (ADR 233): this machine's API image with the rehearsal's agent, the fault and the migration
# given, under the tag rehearsal-<name>; the worker's, the simulator's and the panel's images as they are, under the
# same tag. Its revision says what it is, for the signals (ADR 232).
version() {
  LEDGER_REHEARSAL_CASE=$1 LEDGER_REHEARSAL_FAULT=$2 LEDGER_REHEARSAL_MIGRATION=$3 \
    LEDGER_REHEARSAL_LAST_MIGRATION=$(last_migration) LEDGER_REHEARSAL_REVISION="$revision+rehearsal-$1" \
    docker compose --profile rehearsal build --quiet rehearsal-version
  for image in worker simulator web; do
    docker tag "payments-ledger-$image:latest" "payments-ledger-$image:rehearsal-$1"
  done
}

# The fault and the migration of each of the rehearsal's versions.
version_of_name() {
  case "$1" in
    good) version good none expand ;;
    slow) version slow slow none ;;
    entrance) version entrance entrance none ;;
    contract) version contract none contract ;;
    broken) version broken none broken ;;
    plain) version plain none none ;;
  esac
}

versions() {
  for name in "$@"; do version_of_name "$name"; done
  echo "the rehearsal's versions built from this machine's images: $*"
}

images() {
  docker compose build api worker simulator web
  echo "the images of api, worker, simulator and web built as make up builds them"
}

# The rehearsal's versions removed from this machine: the API's, and the other services' tags.
remove_versions() {
  for name in good slow entrance contract broken plain; do
    for image in api worker simulator web; do
      if docker image inspect "payments-ledger-$image:rehearsal-$name" >/dev/null 2>&1; then
        docker image rm "payments-ledger-$image:rehearsal-$name" >/dev/null
      fi
    done
  done
}

# The version of each case, and the bites'.
name_of_case() {
  case "$1" in
    a) echo good ;;
    b) echo slow ;;
    c) echo entrance ;;
  esac
}

# --- the cluster's state ------------------------------------------------------------------------------------------

# The tag of the version that serves, as Terraform applied it last.
serving_tag() {
  terraform output -raw images_tag
}

# The template hash of the pods of a component's version that serves: its active Service's.
active_hash() {
  ns get rollout.argoproj.io "payments-ledger-$1" --output go-template='{{.status.blueGreen.activeSelector}}'
}

# The tag of the images of a component's pods of that template hash.
tag_of_hash() {
  ns get replicasets --selector "rollouts-pod-template-hash=$2,app.kubernetes.io/component=$1" \
    --output go-template='{{range .items}}{{range .spec.template.spec.containers}}{{.image}}{{"\n"}}{{end}}{{end}}' \
    | head -n 1 | sed 's/@.*//; s/.*://'
}

# The template hash of a component's ReplicaSet of a version: the one whose image carries its tag.
hash_of_tag() {
  ns get replicasets --selector "app.kubernetes.io/component=$1" \
    --output go-template='{{range .items}}{{index .metadata.labels "rollouts-pod-template-hash"}}{{range .spec.template.spec.containers}} {{.image}}{{end}}{{"\n"}}{{end}}' \
    | awk -v tag=":$2" '{ for (i = 2; i <= NF; i++) { image = $i; sub(/@.*/, "", image)
        if (substr(image, length(image) - length(tag) + 1) == tag) { print $1; exit } } }'
}

# The Rollouts not healthy, with their phase, or whose last change the controller has not seen.
unsettled() {
  ns get rollouts.argoproj.io --output go-template='{{range .items}}{{$phase := or .status.phase "New"}}{{if ne (printf "%v" .status.observedGeneration) (printf "%v" .metadata.generation)}}{{.metadata.name}} Unseen{{"\n"}}{{else if ne $phase "Healthy"}}{{.metadata.name}} {{$phase}}{{"\n"}}{{end}}{{end}}'
}

# The second an event of the last change was first noted (deploy/cluster/versions.sh): the line's words after its
# second begin with the words given. Empty when it was not.
noted_at() {
  awk -v what="$1" '{ rest = substr($0, index($0, " ") + 1) } index(rest, what) == 1 { print $1; exit }' "$change_log"
}

# The words noted after an event of the last change: its run's name, for an analysis.
noted_rest() {
  awk -v what="$1" '{ rest = substr($0, index($0, " ") + 1) } index(rest, what) == 1 { print substr(rest, length(what) + 2); exit }' "$change_log"
}

# The value of a PromQL expression that gives one number, asked of the observability's Prometheus from its own pod, at
# the second given or now: 0 when it gives nothing, as a sum over no series is.
promql() {
  if [ -n "${2:-}" ]; then
    answer=$(kubectl --namespace "$observability" exec deploy/observability -- curl --silent --fail --get \
      http://127.0.0.1:9090/api/v1/query --data-urlencode "query=$1" --data-urlencode "time=$2")
  else
    answer=$(kubectl --namespace "$observability" exec deploy/observability -- curl --silent --fail --get \
      http://127.0.0.1:9090/api/v1/query --data-urlencode "query=$1")
  fi
  case "$answer" in
    *'"status":"success"'*) ;;
    *) echo "Prometheus did not answer $1: $answer" >&2; return 1 ;;
  esac
  value=$(echo "$answer" | sed -n 's/.*"value":\[[^,]*,"\([^"]*\)"\].*/\1/p')
  awk -v value="${value:-0}" 'BEGIN { printf "%.0f\n", value }'
}

# The API's requests through the entrance (https; the checks' test traffic reaches a preview over the cluster's own
# http) by the pods of a template hash, of the statuses given, as their telemetry counted them over the seconds given
# up to the second given: each pod's count since it started, at its highest.
entrance_requests() {
  promql "sum(max_over_time(http_server_request_duration_seconds_count{instance=~\"payments-ledger-api-$1-.*\",url_scheme=\"$2\",http_response_status_code=~\"$3\"}[$4s]))" "${5:-}"
}

# The same, but what the pods counted within the seconds given only, up to the second given.
entrance_increase() {
  promql "sum(increase(http_server_request_duration_seconds_count{instance=~\"payments-ledger-api-$1-.*\",url_scheme=\"$2\",http_response_status_code=~\"$3\"}[$4s]))" "${5:-}"
}

# The events the pods of a worker's template hash consumed with an outcome, as their telemetry counted them over the
# seconds given up to the second given: each pod's count since it started, at its highest.
consumed() {
  promql "sum(max_over_time(ledger_events_consumed_total{instance=~\"payments-ledger-worker-$1-.*\",outcome=\"$2\"}[$3s]))" "${4:-}"
}

# The node's memory, sampled by docker stats while a change lasts, until the stop mark is there.
sample_node() {
  : > "$reports/$1-node.txt"
  rm -f "$reports/$1-node.stop"
  (
    while [ ! -f "$reports/$1-node.stop" ]; do
      docker stats --no-stream --format '{{.MemUsage}}' "$node" >> "$reports/$1-node.txt" 2>/dev/null || break
    done
  ) &
  sampler=$!
}

stop_sampling() {
  touch "$reports/$1-node.stop"
  wait "$sampler" 2>/dev/null || true
}

# The highest of the node's memory samples, in GiB.
peak_memory() {
  awk '{ value = $1; unit = value; sub(/^[0-9.]+/, "", unit); sub(/[A-Za-z]+$/, "", value)
      mib = unit == "GiB" ? value * 1024 : unit == "MiB" ? value : unit == "KiB" ? value / 1024 : value / 1048576
      if (mib > peak) peak = mib }
    END { printf "%.1f", peak / 1024 }' "$reports/$1-node.txt"
}

# --- the load -------------------------------------------------------------------------------------------------------

# Maven with the pinned JDK in a one-off container on the cluster's network, as the host's user, over the backend's
# sources, with the tests' Maven cache (a folder of the CI's, LEDGER_MAVEN_CACHE, or the project's volume), with the
# options of docker run given: the load's program, compiled in the background while the cluster comes up, then run
# detached against the entrance, with the certificate of the entrance's authority.
maven() {
  container=$1
  options=$2
  shift 2
  # shellcheck disable=SC2086 # the container's options are separate words on purpose
  one_off $options --name "$container" --memory 2g --memory-swap 2g --tmpfs /tmp:rw,exec,size=256m \
    --user "$LEDGER_TEST_USER" --workdir /workspace --env HOME=/maven --env TZ=UTC \
    --env 'MAVEN_OPTS=-Xmx512m -XX:+UseSerialGC -XX:TieredStopAtLevel=1' \
    --env "MVNW_REPOURL=${MVNW_REPOURL:-}" --env "MAVEN_ARGS=${MAVEN_ARGS:-}" \
    --volume "$PWD/backend:/workspace" --volume "$PWD/docs:/docs:ro" --volume "$maven_cache:/maven" \
    "$(pinned java-jdk)" ./mvnw --batch-mode --no-transfer-progress --quiet -P tests -pl tests -am "$@"
}

# The one-off container joins the cluster's network, which exists once kind begins to create the cluster: until then the
# compilation waits, asking Docker, and gives up if the cluster's creation ended without it (the mark up.ended).
compile_load() {
  until docker network inspect "$network" >/dev/null 2>&1; do
    if [ -f "$reports/up.ended" ]; then
      echo "The cluster's network $network did not appear while the cluster was created: the load was not compiled." \
        > "$reports/load-compile.log"
      echo 1 > "$reports/load-compile.code"
      return 0
    fi
    sleep 2
  done
  maven "$loader-compile" "" test-compile > "$reports/load-compile.log" 2>&1
  echo "$?" > "$reports/load-compile.code"
}

# A count the load last wrote: at, answered, refused, failed, lost or busy; nothing before it writes one.
figure() {
  sed -n "s/^\(.* \)*$1=\([0-9]*\).*/\2/p" "${2:-$marks/rehearsal-figures}" 2>/dev/null || true
}

# The load's container started apart, detached, its output followed into the reports; then waited for until it has
# set up its organization and moved money for a while, at most fifteen minutes (Maven's first run).
start_load() {
  if [ -f "$reports/load-compile.code" ] && [ "$(cat "$reports/load-compile.code")" != 0 ]; then
    tail -n 30 "$reports/load-compile.log"
    echo "The load could not be compiled."
    return 1
  fi
  mkdir -p "$marks"
  rm -f "$marks"/rehearsal-* "$marks"/summary.txt
  started_load=$(date +%s)
  maven "$loader" "--detach --volume $CLUSTER_DIR/authority.crt:/authority.crt:ro" test \
    -Dsurefire.failIfNoSpecifiedTests=false -Dledger.tests.database=cluster \
    -Dledger.tests.api="$(entrance_url)" -Dledger.tests.simulator="$(entrance_url)/simulator" \
    -Dledger.tests.authority=/authority.crt -Dledger.tests.excluded= -Dgroups=stack-alerts \
    -Dtest=AlertRehearsalLoadTest -Dledger.tests.rehearsal.steady="${VERSIONS_LOAD_THREADS:-4}" \
    -Dledger.tests.marks=/workspace/tests/target/versions/load \
    -Dledger.tests.summary=/workspace/tests/target/versions/load/summary.txt > /dev/null
  docker logs --follow "$loader" > "$reports/load-output.log" 2>&1 &
  deadline=$(($(date +%s) + 900))
  while :; do
    answered=$(figure answered)
    if [ -n "$answered" ] && [ "$answered" -ge 40 ]; then
      break
    fi
    if ! docker container inspect "$loader" >/dev/null 2>&1; then
      tail -n 30 "$reports/load-output.log"
      echo "The load ended before it moved money."
      return 1
    fi
    if [ "$(date +%s)" -ge "$deadline" ]; then
      tail -n 30 "$reports/load-output.log"
      echo "The load had not moved money fifteen minutes after it started."
      return 1
    fi
    sleep 2
  done
  echo "the load through the entrance, with ${VERSIONS_LOAD_THREADS:-4} threads: $answered operations that move money answered well in its first $(($(date +%s) - started_load)) s"
}

# The load told to end, and waited for, at most two minutes; then stopped.
stop_load() {
  docker container inspect "$loader" >/dev/null 2>&1 || return 0
  mkdir -p "$marks"
  touch "$marks/rehearsal-done"
  deadline=$(($(date +%s) + 120))
  while docker container inspect "$loader" >/dev/null 2>&1; do
    if [ "$(date +%s)" -ge "$deadline" ]; then
      docker stop "$loader" >/dev/null 2>&1 || true
      break
    fi
    sleep 1
  done
  rm -f "$marks/rehearsal-pause"
}

# The load paused: no operation starts while the mark is there, and it is waited for, at most two minutes, until a
# count the load wrote after the mark says no operation is on its way.
pause_load() {
  touch "$marks/rehearsal-pause"
  after=$((($(date +%s) + 1) * 1000))
  deadline=$(($(date +%s) + 120))
  while :; do
    at=$(figure at)
    busy=$(figure busy)
    if [ -n "$at" ] && [ "$at" -ge "$after" ] && [ "$busy" = 0 ]; then
      echo "the load paused: no operation on its way"
      return 0
    fi
    if ! docker container inspect "$loader" >/dev/null 2>&1; then
      echo "The load is not running."
      return 1
    fi
    if [ "$(date +%s)" -ge "$deadline" ]; then
      echo "The load still had operations on their way two minutes after its pause: $(cat "$marks/rehearsal-figures")"
      return 1
    fi
    sleep 1
  done
}

resume_load() {
  rm -f "$marks/rehearsal-pause"
}

# The operations of the load that failed (a server error) or got no answer between two seconds, both included.
failures_between() {
  [ -f "$marks/rehearsal-failures" ] || return 0
  awk -v from="$(($1 * 1000))" -v to="$((($2 + 1) * 1000))" '$1 >= from && $1 < to' "$marks/rehearsal-failures"
}

count_failures() {
  failures_between "$1" "$2" | wc -l | tr -d ' '
}

# What the load counted between two copies of its figures: "<answered> <refused> <failed> <lost>".
counted_between() {
  for name in answered refused failed lost; do
    echo $(($(figure "$name" "$2") - $(figure "$name" "$1")))
  done | tr '\n' ' '
}

# --- the panel ------------------------------------------------------------------------------------------------------

# A step of the check of a screen opened before a change (deploy/test/versions/panel.mjs), through the entrance.
panel() {
  mkdir -p "$session"
  one_off --tmpfs /tmp:size=16m --memory 128m --memory-swap 128m --user "$LEDGER_TEST_USER" \
    --env LEDGER_PANEL_URL="$(entrance_url)" --env NODE_EXTRA_CA_CERTS=/checks/authority.crt \
    --volume "$PWD/deploy/test/versions/panel.mjs:/checks/panel.mjs:ro" \
    --volume "$PWD/docs/api/openapi.json:/checks/openapi.json:ro" \
    --volume "$CLUSTER_DIR/authority.crt:/checks/authority.crt:ro" --volume "$session:/state" \
    "$(pinned node)" node /checks/panel.mjs "$1"
}

# --- the invariants and the events ----------------------------------------------------------------------------------

# make invariants ON=cluster, again while a rule cannot be evaluated yet (the projection catching up), at most three
# minutes; a rule that fails fails at once.
invariants() {
  deadline=$(($(date +%s) + 180))
  while :; do
    out=$(make --no-print-directory invariants ON=cluster 2>&1) || true
    case "$out" in
      *'"ok":true'*'"rulesNotEvaluable":0,'*'"organizationsBusy":0,'*)
        echo "$out"
        echo "with the load paused, every invariant of the $(echo "$out" | sed -n 's/.*"organizations":\([0-9]*\).*/\1/p') organizations of the cluster's database holds, the movements projection matching the ledger line by line"
        return 0
        ;;
      *'"outcome":"busy"'*) ;; # still being evaluated elsewhere: asked again, as a rule not evaluable yet
      *'"ok":false'*)
        echo "$out"
        echo "An invariant fails."
        return 1
        ;;
    esac
    if [ "$(date +%s)" -ge "$deadline" ]; then
      echo "$out"
      echo "Some invariants could still not be evaluated after three minutes, or the worker did not answer."
      return 1
    fi
    sleep 5
  done
}

# The labels of the pods the worker's network policy selects, as YAML lines.
worker_labels() {
  ns get networkpolicy payments-ledger-worker \
    --output go-template='{{range $name, $value := .spec.podSelector.matchLabels}}    {{$name}}: {{$value}}{{"\n"}}{{end}}'
}

# The labels of the pods the observability's network policy admits to Prometheus's port, as YAML lines.
reader_labels() {
  kubectl --namespace "$observability" get networkpolicy observability \
    --output go-template='{{range .spec.ingress}}{{$reads := false}}{{range .ports}}{{if eq (print .port) "9090"}}{{$reads = true}}{{end}}{{end}}{{if $reads}}{{range .from}}{{range $name, $value := .podSelector.matchLabels}}    {{$name}}: {{$value}}{{"\n"}}{{end}}{{end}}{{end}}{{end}}'
}

# A pod of a namespace, with the labels given and the security the namespace demands, that runs a script of sh in an
# image the node holds and ends; its output into the reports, at most two minutes.
pod_run() {
  space=$1 pod=$2 labels=$3 image=$4 memory=$5 script=$6
  kubectl --namespace "$space" delete pod "$pod" --ignore-not-found --wait=true >/dev/null
  kubectl --namespace "$space" apply --filename - >/dev/null <<EOF
apiVersion: v1
kind: Pod
metadata:
  name: $pod
  labels:
$labels
spec:
  restartPolicy: Never
  automountServiceAccountToken: false
  enableServiceLinks: false
  securityContext:
    runAsNonRoot: true
    runAsUser: 1000
    runAsGroup: 1000
    seccompProfile:
      type: RuntimeDefault
  containers:
    - name: run
      image: $image
      imagePullPolicy: Never
      command: ["sh", "-c"]
      args:
        - |
$(printf '%s\n' "$script" | sed 's/^/          /')
      env:
        - name: KAFKA_HEAP_OPTS
          value: -Xmx128m
        - name: LOG_DIR
          value: /tmp
      resources:
        requests:
          cpu: 100m
          memory: $memory
        limits:
          cpu: "1"
          memory: $memory
      securityContext:
        runAsNonRoot: true
        allowPrivilegeEscalation: false
        readOnlyRootFilesystem: true
        capabilities:
          drop: [ALL]
      volumeMounts:
        - name: tmp
          mountPath: /tmp
  volumes:
    - name: tmp
      emptyDir:
        medium: Memory
        sizeLimit: 16Mi
EOF
  deadline=$(($(date +%s) + 120))
  while :; do
    phase=$(kubectl --namespace "$space" get pod "$pod" --output go-template='{{.status.phase}}')
    case "$phase" in
      Succeeded | Failed) break ;;
    esac
    if [ "$(date +%s)" -ge "$deadline" ]; then
      kubectl --namespace "$space" describe pod "$pod" | tail -n 15
      kubectl --namespace "$space" delete pod "$pod" --wait=false >/dev/null
      echo "The pod $pod did not end within two minutes."
      return 1
    fi
    sleep 2
  done
  kubectl --namespace "$space" logs "$pod" > "$reports/$pod.txt" 2>&1 || true
  kubectl --namespace "$space" delete pod "$pod" --wait=false >/dev/null
  [ "$phase" = Succeeded ] || { cat "$reports/$pod.txt"; echo "The pod $pod failed."; return 1; }
}

# Whether a pod with those labels in that namespace reaches each target: "<target> open|closed ...".
reaches() {
  space=$1 pod=$2 labels=$3
  shift 3
  # shellcheck disable=SC2016 # the pod's own shell expands the loop's variable, not this one
  pod_run "$space" "$pod" "$labels" "$(pinned postgres | sed 's/@.*//')" 32Mi "for target in $*; do
  if nc -w 3 \"\${target%:*}\" \"\${target#*:}\" < /dev/null > /dev/null 2>&1; then echo \"\$target open\"; else echo \"\$target closed\"; fi
done" >&2
  awk '{ printf "%s %s ", $1, $2 }' "$reports/$pod.txt"
}

# Who may ask the observability's Prometheus (ADR 228): Argo Rollouts' controller alone, by a rule that names its pods
# and Prometheus's port; a pod with its labels in its namespace reaches the port, another pod there does not, nor a pod of
# the product's namespace that is none of the product's, nor one with the worker's labels (which reaches the collector).
policies() {
  prometheus=observability.$observability.svc.cluster.local:9090
  collector=observability.$observability.svc.cluster.local:4318
  readers=$(reader_labels)
  [ -n "$readers" ] || { echo "The observability's network policy admits nobody to Prometheus's port."; return 1; }
  controller=$(reaches argo-rollouts versions-controller-alike "$readers" "$prometheus")
  stranger=$(reaches argo-rollouts versions-stranger "    app.kubernetes.io/name: versions-stranger" "$prometheus")
  intruder=$(reaches "$namespace" versions-intruder "    app.kubernetes.io/name: versions-intruder" "$prometheus")
  alike=$(reaches "$namespace" versions-worker-alike "$(worker_labels)" "$prometheus" "$collector")
  echo "controller-alike: $controller"
  echo "stranger: $stranger"
  echo "intruder: $intruder"
  echo "worker-alike: $alike"
  [ "$controller" = "$prometheus open " ] && [ "$stranger" = "$prometheus closed " ] \
    && [ "$intruder" = "$prometheus closed " ] && [ "$alike" = "$prometheus closed $collector open " ] \
    || { echo "Prometheus's port admits another pod than Argo Rollouts' controller, or not the controller."; return 1; }
  echo "Prometheus's port admits Argo Rollouts' controller alone: a pod with its labels in its namespace reached it; another pod there, a pod of the product's namespace that is none of the product's, and one with the worker's labels (which reached the collector) did not"
}

# Every consumer group's lag on its topics, as Kafka itself tells it (a pod with the worker's labels, which Kafka
# admits, runs Kafka's own tool): "<group> <lag>", one line each.
lags() {
  pod_run "$namespace" versions-groups "$(worker_labels)" "$(pinned kafka | sed 's/@.*//')" 384Mi \
    "/opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server kafka:9092 --describe --all-groups" >&2
  awk '$1 ~ /^ledger\./ && $6 ~ /^[0-9]+$/ { lag[$1] += $6 } END { for (group in lag) print group, lag[group] }' \
    "$reports/versions-groups.txt" | sort
}

# With the load paused and the invariants held: no event waits in the outbox, every consumer group has read all of its
# topics, none put an event aside as failed, and the workers of both versions consumed events while they lived side by
# side, each applied once whichever consumed it (the inbox, ADR 82; the projection matched the ledger). What the load's
# last operations set off goes on for a few seconds after its pause, as the bank's answers to a batch of payouts and
# their entries, whose events are on their way at that moment: the outbox is asked until it is empty, then Kafka until
# every group has caught up, a minute at most each.
events() {
  deadline=$(($(date +%s) + 60))
  while :; do
    waiting=$(psql_cluster -c "select count(*) from common.outbox where published_at is null")
    [ "$waiting" != 0 ] || break
    if [ "$(date +%s)" -ge "$deadline" ]; then
      echo "$waiting events still wait in the outbox, a minute after the invariants held."
      return 1
    fi
    sleep 2
  done
  deadline=$(($(date +%s) + 60))
  while :; do
    groups=$(lags)
    [ -n "$groups" ] || { echo "Kafka named no consumer group of the product's."; return 1; }
    behind=$(echo "$groups" | awk '$2 != 0')
    [ -n "$behind" ] || break
    if [ "$(date +%s)" -ge "$deadline" ]; then
      echo "$groups"
      echo "Consumer groups that have not read all of their topics a minute after the outbox emptied: $behind"
      return 1
    fi
    sleep 2
  done
  echo "$groups"
  put_aside=$(promql "max(ledger_events_consumer_failed)")
  [ "$put_aside" = 0 ] || { echo "A consumer put $put_aside events aside as failed."; return 1; }
  window=$(($(date +%s) - case_began + 60))
  both=""
  for hash in $case_workers; do
    applied=$(consumed "$hash" applied "$window")
    again=$(consumed "$hash" duplicate "$window")
    both="$both, the worker's pods $hash ($(tag_of_hash worker "$hash")) applied $applied and found $again applied already"
  done
  echo "no event waits in the outbox, every one of the $(echo "$groups" | wc -l | tr -d ' ') consumer groups read all of its topics and none put an event aside$both: each event had one effect"
}

# The load paused, the invariants and the events checked, and the load resumed: at the end of each case.
standstill() {
  check "$1-standstill" pause_load
  check "$1-invariants" invariants
  check "$1-events" events
  resume_load
}

# --- a change and its cases ---------------------------------------------------------------------------------------

# A change of version by deploy/cluster/versions.sh, its lines shown and kept in the reports, its exit code in a file,
# with the node's memory sampled meanwhile.
change() {
  label=$1
  shift
  # A change refused before it begins leaves the last one's events: none of them may count for this one.
  mkdir -p "$(dirname "$change_log")"
  : > "$change_log"
  sample_node "$label"
  # Its output apart from the reports of the checks, one of which bears the case's change's name.
  { "$@" 2>&1; echo "$?" > "$reports/$label-change.code"; } | tee "$reports/$label-change.out" | sed 's/^/    /'
  stop_sampling "$label"
}

code_of() {
  cat "$reports/$1-change.code" 2>/dev/null || echo missing
}

# The facts of a change every case notes before it starts: the version serving and its pods, the load's count.
before_case() {
  case_began=$(date +%s)
  start=$(serving_tag)
  old_api=$(active_hash api)
  old_web=$(active_hash web)
  old_worker=$(active_hash worker)
  cp "$marks/rehearsal-figures" "$reports/$1-figures-before"
}

after_case() {
  case_ended=$(date +%s)
  cp "$marks/rehearsal-figures" "$reports/$1-figures-after"
  ns get analysisruns.argoproj.io --output yaml > "$reports/$1-analysisruns.yaml" 2>&1 || true
}

# No operation of the load failed while the change lasted, or how many and which.
requests() {
  set -- $(counted_between "$reports/$1-figures-before" "$reports/$1-figures-after") "$1"
  lost=$(count_failures "$case_began" "$case_ended")
  failures_between "$case_began" "$case_ended"
  [ "$lost" -eq 0 ] || { echo "$lost operations of the load failed or got no answer while the change lasted (above)."; return 1; }
  echo "while the change lasted ($((case_ended - case_began)) s), the load's operations through the entrance: $1 answered well, $2 refused for the caller (the rules of the ledger), none failed or without an answer"
}

# Every component serves the tag given, every Rollout healthy.
serving() {
  waiting=$(unsettled)
  [ -z "$waiting" ] || { echo "Rollouts not healthy: $waiting"; return 1; }
  for component in api worker web simulator; do
    tag=$(tag_of_hash "$component" "$(active_hash "$component")")
    [ "$tag" = "$1" ] || { echo "The $component serves $tag, not $1."; return 1; }
  done
}

# Seconds between two events of the last change.
between() {
  from=$(noted_at "$1")
  to=$(noted_at "$2")
  [ -n "$from" ] && [ -n "$to" ] && echo $((to - from)) || echo "?"
}

# (a) The change to a good version held: the API switched after both analyses; the panel of the version before was used
# against the new API; then the others switched.
a_switch() {
  code=$(code_of a)
  [ "$code" = 0 ] || { tail -n 25 "$reports/a-change.out"; echo "The change to the good version did not hold (it ended with $code)."; return 1; }
  [ "$(cat "$reports/a-finish.code" 2>/dev/null)" = 0 ] \
    || { tail -n 10 "$reports/a-finish.log"; echo "The worker, the panel or the simulator did not switch."; return 1; }
  after=$(serving_tag)
  [ "$after" != "$start" ] || { echo "The version $start still serves."; return 1; }
  serving "$after"
  # The product's series at once, both versions' (ADR 207: at most 12,000 from a stack, 2,500 from one process).
  span=$((case_ended - case_began + 60))
  series=$(promql "max_over_time(count({service_namespace=\"payments-ledger\"})[${span}s:15s])" "$case_ended")
  one=$(promql "max_over_time(max(count by (instance) ({service_namespace=\"payments-ledger\"}))[${span}s:15s])" "$case_ended")
  echo "from $start to $after: migrated and applied in $(between from applied) s, the new version up beside the one serving $(between applied up) s later, the analysis before passed in $(between "before Running" "before Successful") s, the entrance's traffic switched, the analysis after passed in $(between "after Running" "after Successful") s, then the worker, the panel and the simulator switched; $((case_ended - case_began)) s in all; the node's memory at most $(peak_memory a) GiB of its 12; the product's series at most $series at once, $one from one process"
}

# (a) A screen opened before the change, through the panel of the version before, against the new API (ADR 231).
a_panel() {
  cat "$reports/a-panel-before.log" 2>/dev/null
  [ "$(cat "$reports/a-panel-before.code" 2>/dev/null)" = 0 ] || { echo "The panel's session before the change could not be made."; return 1; }
  [ "$(cat "$reports/a-panel-after.code" 2>/dev/null)" = 0 ] || { cat "$reports/a-panel-after.log" 2>/dev/null; echo "The panel of the version before did not work with the new API."; return 1; }
  cat "$reports/a-panel-after.log"
  echo "$(tail -n 1 "$reports/a-panel-after.log"); the panel's pods $old_web served it, the API's pods $(cat "$reports/a-panel-api.txt") answered"
}

# (a) While the change was under way, the API switched and the others waiting, the projection's rebuild, which runs in
# one worker's pod while the workers of both versions consume, refused to run.
a_single() {
  [ -f "$reports/a-single.out" ] || { echo "The change did not stop with the others waiting: the rebuild was not tried."; return 1; }
  cat "$reports/a-single.out"
  [ "$(cat "$reports/a-single.code")" != 0 ] || { echo "The projection's rebuild ran while the change was under way."; return 1; }
  grep -q '^A change of version is under way' "$reports/a-single.out" || { echo "The rebuild did not refuse for the change under way."; return 1; }
  echo "with the API switched and the worker, the panel and the simulator waiting, make projection-rebuild ON=cluster refused to run, and named the change under way"
}

# (a) The version before answered the entrance on the new schema while both lived: from the new version's migration
# until the switch (or until the change ended without one), its API's pods answered the entrance with no server error,
# and the load lost nothing.
a_schema() {
  migrated=$(noted_at applied)
  [ -n "$migrated" ] || { echo "The new version's migration did not run."; return 1; }
  until=$(noted_at switched)
  [ -n "$until" ] || until=$(noted_at undone)
  [ -n "$until" ] || until=$case_ended
  window=$((until - migrated))
  [ "$window" -gt 0 ] || window=1
  answered=$(entrance_increase "$old_api" https '2..' "$window" "$until")
  broken=$(entrance_increase "$old_api" https '5..' "$window" "$until")
  lost=$(count_failures "$migrated" "$until")
  failures_between "$migrated" "$until"
  history=$(psql_cluster -c "select version || ' ' || description || ' ' || success from public.flyway_schema_history where version like '%.1' order by installed_rank desc limit 1")
  echo "the new version's migration in the database: $history"
  [ "$broken" -eq 0 ] && [ "$lost" -eq 0 ] && [ "$answered" -gt 0 ] || {
    echo "While both lived ($window s), the version before (its API's pods $old_api) answered $answered requests of the entrance well and $broken with a server error, and the load lost $lost operations: it did not keep working on the new schema."
    return 1
  }
  echo "while both lived ($window s from the new version's migration to the switch), the version before (its API's pods $old_api) answered $answered requests of the entrance on the new schema, none with a server error, and the load lost none"
}

# (b) The change to a version that breaks an indicator from birth was undone by the analysis before, which names it, and
# the version before serves.
b_change() {
  code=$(code_of b)
  [ "$code" = 1 ] || { tail -n 25 "$reports/b-change.out"; echo "The change to the broken version ended with $code, not as undone (1)."; return 1; }
  [ -n "$(noted_at "before Failed")" ] || { echo "The analysis before did not fail."; return 1; }
  [ -z "$(noted_at switched)" ] || { echo "The entrance's traffic switched to the broken version."; return 1; }
  [ -n "$(noted_at undone)" ] || { echo "The change was not undone."; return 1; }
  serving "$start"
  run=$(noted_rest "before Failed")
  indicators=$(ns get analysisruns.argoproj.io "$run" --output go-template='{{range .status.metricResults}}{{if eq .phase "Failed"}}{{.name}}{{$value := "-"}}{{range .measurements}}{{$value = or .value "-"}}{{end}} ({{$value}}) {{end}}{{end}}')
  case "$indicators" in
    *money-latency*) ;;
    *) echo "The analysis before failed on $indicators, not on the latency of the operations that move money."; return 1 ;;
  esac
  echo "the analysis before failed $(between "before Running" "before Failed") s after it started, on ${indicators% }; the change was undone and $start serves again, as before"
}

# (b) The broken version never answered a request of the entrance: its API's pods counted none over https, only the
# checks' test traffic over the cluster's http; the version before's pods answered the entrance meanwhile.
b_entrance() {
  broken=$(noted_rest up)
  [ -n "$broken" ] || broken=$(hash_of_tag api "$(cat "$reports/b-tag.txt")")
  [ -n "$broken" ] || { echo "The broken version's API pods are not known."; return 1; }
  window=$((case_ended - case_began + 60))
  entrance=$(entrance_requests "$broken" https '.*' "$window" "$case_ended")
  checks=$(entrance_requests "$broken" http '.*' "$window" "$case_ended")
  served=$(entrance_increase "$old_api" https '.*' "$((case_ended - case_began))" "$case_ended")
  [ "$entrance" -eq 0 ] && [ "$checks" -gt 0 ] && [ "$served" -gt 0 ] || {
    echo "The broken version's API pods ($broken) counted $entrance requests of the entrance and $checks of the checks; the version before's ($old_api), $served of the entrance."
    return 1
  }
  echo "the broken version's API pods ($broken) answered no request of the entrance and $checks of the checks' test traffic; meanwhile the version before's ($old_api) answered $served of the entrance"
}

# (b) What the broken version's worker did while it lived beside the serving one (ADR 230): the events it applied and
# those it found applied already; its pods ended, and what it took is consumed (the events check after).
b_worker() {
  broken=$(hash_of_tag worker "$(cat "$reports/b-tag.txt")")
  [ -n "$broken" ] || { echo "The broken version's worker is not known."; return 1; }
  [ -z "$(noted_at held)" ] || { echo "The broken version's change held: its worker serves."; return 1; }
  # Argo Rollouts keeps an aborted version's pods for half a minute (its abortScaleDownDelaySeconds), and the worker goes
  # on consuming meanwhile: it is waited for, at most two minutes.
  deadline=$(($(date +%s) + 120))
  while [ -n "$(ns get pods --selector "rollouts-pod-template-hash=$broken,app.kubernetes.io/component=worker" --output name)" ]; do
    if [ "$(date +%s)" -ge "$deadline" ]; then
      echo "The broken version's worker (pods $broken) still runs two minutes after the change was undone."
      return 1
    fi
    sleep 2
  done
  gone=$(date +%s)
  window=$((gone - case_began + 60))
  applied=$(consumed "$broken" applied "$window" "$gone")
  again=$(consumed "$broken" duplicate "$window" "$gone")
  [ "$applied" -gt 0 ] || { echo "The broken version's worker applied no event: it did not consume beside the serving one."; return 1; }
  echo "the broken version's worker (pods $broken) consumed from birth beside the serving one, in the same consumer groups, and was gone $((gone - $(noted_at undone))) s after the change was undone: it applied $applied events of the ledger and found $again applied already; its partitions went back to the worker that serves"
}

# (c) The change to a version that breaks an indicator once it serves: the analysis before passed, the traffic switched,
# the analysis after failed, and the traffic went back by itself.
c_change() {
  code=$(code_of c)
  [ "$code" = 1 ] || { tail -n 25 "$reports/c-change.out"; echo "The change to the broken version ended with $code, not as undone (1): the traffic did not go back."; return 1; }
  for event in "before Successful" switched "after Failed" back undone; do
    [ -n "$(noted_at "$event")" ] || { cat "$change_log"; echo "The change did not note '$event'."; return 1; }
  done
  serving "$start"
  run=$(noted_rest "after Failed")
  indicators=$(ns get analysisruns.argoproj.io "$run" --output go-template='{{range .status.metricResults}}{{if eq .phase "Failed"}}{{.name}}{{$value := "-"}}{{range .measurements}}{{$value = or .value "-"}}{{end}} ({{$value}}) {{end}}{{end}}')
  echo "the analysis after failed on ${indicators% }: the entrance's traffic went back to the version before by itself, and $start serves again"
}

# (c) How long until the analysis after saw it and the traffic went back, how many operations failed meanwhile, and none
# after.
c_detection() {
  switched=$(noted_at switched)
  back=$(noted_at back)
  [ -n "$switched" ] && [ -n "$back" ] || { echo "The traffic did not switch and go back."; return 1; }
  # The change command looks every 2 s: it notes the switch and the return up to 3 s after Argo Rollouts made them, so
  # the time the broken version served is taken 3 s wider at each end.
  during=$(count_failures $((switched - 3)) $((back + 2)))
  after=$(count_failures $((back + 3)) "$case_ended")
  before=$(count_failures "$case_began" $((switched - 4)))
  failures_between "$case_began" "$case_ended"
  [ "$before" -eq 0 ] && [ "$after" -eq 0 ] || {
    echo "Operations of the load failed outside the time the broken version served: $before before it, $after after the traffic went back."
    return 1
  }
  answered503=$(failures_between $((switched - 3)) $((back + 2)) | grep -c ' failed 503' || true)
  echo "the analysis after saw it $(between switched "after Failed") s after the switch, and the entrance's traffic was back on the version before $((back - switched)) s after it (seen every 2 s); meanwhile $during of the load's operations failed ($answered503 answered 503 by the broken version), and none before or after"
}

# --- the cases ----------------------------------------------------------------------------------------------------

run_a() {
  version_name=$1
  say "(a) to a good version with a migration of its own ($version_name):"
  before_case a
  CLUSTER_IMAGES="rehearsal-$version_name" sh deploy/cluster/cluster.sh tag > "$reports/a-tag.txt"
  { panel before 2>&1; echo "$?" > "$reports/a-panel-before.code"; } > "$reports/a-panel-before.log"
  change a env VERSION_CHANGE_UNTIL=api CLUSTER_IMAGES="rehearsal-$version_name" sh deploy/cluster/versions.sh change
  if [ "$(code_of a)" = 0 ]; then
    active_hash api > "$reports/a-panel-api.txt"
    if [ "$(active_hash web)" = "$old_web" ] && [ "$(cat "$reports/a-panel-api.txt")" != "$old_api" ]; then
      { panel after 2>&1; echo "$?" > "$reports/a-panel-after.code"; } > "$reports/a-panel-after.log"
    else
      echo "the panel had switched already, or the API had not" > "$reports/a-panel-after.log"
      echo 1 > "$reports/a-panel-after.code"
    fi
    # The others still wait: an operation that runs in one worker's pod must refuse.
    { make --no-print-directory projection-rebuild ON=cluster 2>&1; echo "$?" > "$reports/a-single.code"; } > "$reports/a-single.out"
    { sh deploy/cluster/versions.sh finish 2>&1; echo "$?" > "$reports/a-finish.code"; } | tee "$reports/a-finish.log" | sed 's/^/    /'
  fi
  after_case a
  case_workers="$old_worker $(hash_of_tag worker "$(cat "$reports/a-tag.txt")")"
  check a-switch a_switch
  check a-panel a_panel
  check a-single a_single
  check a-requests requests a
  check a-schema a_schema
  standstill a
}

run_b() {
  version_name=$1
  say "(b) to a version that breaks an indicator from birth ($version_name):"
  before_case b
  CLUSTER_IMAGES="rehearsal-$version_name" sh deploy/cluster/cluster.sh tag > "$reports/b-tag.txt"
  change b env CLUSTER_IMAGES="rehearsal-$version_name" sh deploy/cluster/versions.sh change
  after_case b
  broken_worker=$(hash_of_tag worker "$(cat "$reports/b-tag.txt")")
  case_workers="$old_worker $broken_worker"
  check b-change b_change
  check b-entrance b_entrance
  check b-requests requests b
  check b-worker b_worker
  standstill b
}

run_c() {
  version_name=$1
  say "(c) to a version that breaks an indicator once it serves ($version_name):"
  before_case c
  CLUSTER_IMAGES="rehearsal-$version_name" sh deploy/cluster/cluster.sh tag > "$reports/c-tag.txt"
  change c env CLUSTER_IMAGES="rehearsal-$version_name" sh deploy/cluster/versions.sh change
  after_case c
  case_workers="$old_worker $(hash_of_tag worker "$(cat "$reports/c-tag.txt")")"
  check c-change c_change
  check c-detection c_detection
  standstill c
}

# The workers of a case for the events check, for a case a: the one before and the new one.
run_case() {
  case "$1" in
    a)
      run_a "${2:-good}"
      ;;
    b) run_b "${2:-slow}" ;;
    c) run_c "${2:-entrance}" ;;
  esac
}

# --- whole, single and bites --------------------------------------------------------------------------------------

up() {
  sh deploy/cluster/up.sh
  echo "the cluster created in the blue-green form, with the analyses' rehearsal windows, this machine's images loaded and every workload ready"
}

demo() {
  sh deploy/cluster/operate.sh demo
  echo "the synthetic demo data loaded through the entrance"
}

# What this machine's home has where the tools would write, and Docker's networks and volumes, to compare at the end.
machine_state() {
  for place in .kube .terraform.d .config .cache; do
    if [ -d "$MACHINE_HOME/$place" ]; then
      echo "$place: $(ls -A "$MACHINE_HOME/$place" | tr '\n' ' ')"
    else
      echo "$place: absent"
    fi
  done
  echo "networks: $(docker network ls --format '{{.Name}}' | sort | tr '\n' ' ')"
  echo "volumes: $(docker volume ls --quiet | sort | tr '\n' ' ')"
}

collect_logs() {
  mkdir -p "$reports/logs"
  for pod in $(ns get pods --output go-template='{{range .items}}{{.metadata.name}} {{end}}' 2>/dev/null); do
    for container in $(ns get pod "$pod" --output go-template='{{range .spec.containers}}{{.name}} {{end}}' 2>/dev/null); do
      ns logs "$pod" --container "$container" > "$reports/logs/$pod.$container.log" 2>&1 || true
    done
  done
  kubectl --namespace argo-rollouts logs deployment/argo-rollouts > "$reports/logs/argo-rollouts.log" 2>&1 || true
}

down() {
  sh deploy/cluster/down.sh
  left=$(docker ps --all --quiet --filter "label=com.iamcesarcuellar.ledger.cluster=$cluster")
  [ -z "$left" ] || { echo "Containers of the rehearsal are left: $left"; return 1; }
  machine_state > "$reports/machine-after.txt"
  if ! diff "$reports/machine-before.txt" "$reports/machine-after.txt"; then
    echo "This machine's home or Docker's networks and volumes differ from before the rehearsal (above)."
    return 1
  fi
  echo "nothing of the cluster is left: no container, network, volume or context; nothing written into this machine's home; Docker's networks and volumes as they were"
}

whole_finish() {
  trap - EXIT INT TERM
  stop_load
  if [ -z "$collected" ] && cluster_exists; then
    collect_logs
  fi
  check down down
  remove_versions
  rm -rf "$session"
  if [ -n "$failed" ]; then
    say "make test-versions: failed in$failed, after $(($(date +%s) - started)) s. The reports are in $reports."
    exit 1
  fi
  say "make test-versions: every check passed in $(($(date +%s) - started)) s, and nothing of the cluster is left."
}

# The cluster that is up, as a case on it needs it: blue-green, the rehearsal's windows, no change under way, the load's
# certificate there, and the development stack down.
ready_for_a_case() {
  cluster_exists || { echo "The local cluster is not up: make cluster-up CLUSTER_BLUE_GREEN=on CLUSTER_ANALYSIS=rehearsal." >&2; exit 1; }
  ns get rollout.argoproj.io payments-ledger-api >/dev/null 2>&1 \
    || { echo "The local cluster is not in the blue-green form: make cluster-up CLUSTER_BLUE_GREEN=on CLUSTER_ANALYSIS=rehearsal." >&2; exit 1; }
  terraform_init
  windows=$(terraform output -raw analysis 2>/dev/null || true)
  [ "$windows" = rehearsal ] \
    || { echo "The local cluster's analyses have the $windows windows, not the rehearsal's: make cluster-down, then make cluster-up CLUSTER_BLUE_GREEN=on CLUSTER_ANALYSIS=rehearsal." >&2; exit 1; }
  waiting=$(unsettled)
  [ -z "$waiting" ] || { echo "A change of version is under way, or was left halfway: $waiting (make cluster-versions)." >&2; exit 1; }
}

# The bite's copy of the chart, with one defense taken away; checked to differ from the chart where it must.
bite_chart() {
  copy=$CLUSTER_DIR/bite/chart
  rm -rf "$CLUSTER_DIR/bite"
  mkdir -p "$CLUSTER_DIR/bite"
  cp -R deploy/chart "$copy"
  case "$1" in
    no-before)
      sed '/^    prePromotionAnalysis:$/,/podTemplateHashValue: Latest$/d' deploy/chart/templates/_helpers.tpl \
        > "$copy/templates/_helpers.tpl"
      ! grep -q prePromotionAnalysis "$copy/templates/_helpers.tpl" || return 1
      ;;
    no-after)
      sed '/^    postPromotionAnalysis:$/,/podTemplateHashValue: Latest$/d' deploy/chart/templates/_helpers.tpl \
        > "$copy/templates/_helpers.tpl"
      ! grep -q postPromotionAnalysis "$copy/templates/_helpers.tpl" || return 1
      ;;
    always-true)
      sed '/- name: money-latency/,/- name: /{
          s/^\( *\)1 - sum(rate(http_server_request_duration_seconds_bucket.*$/\1vector(0)/
          /^ *\/ sum(rate(http_server_request_duration_seconds_count.*$/d
        }' deploy/chart/templates/versions.yaml > "$copy/templates/versions.yaml"
      [ "$(grep -c '^ *vector(0)$' "$copy/templates/versions.yaml")" -eq 2 ] || return 1
      ;;
  esac
  # The copy differs from the chart, in that file only.
  [ "$(diff -qr deploy/chart "$copy" | wc -l)" -eq 1 ] || return 1
  echo "$copy"
}

# A cluster left as the case found it: the load ended, the case's migration taken back out of the cluster's database
# (as its owner, in its own pod: never the development database), the version that served serving again with the
# repository's chart, and the rehearsal's versions removed from this machine.
restore() {
  stop_load
  unset TF_VAR_chart
  # A change that could not go on may have left Argo Rollouts' controller away.
  if [ "$(kubectl --namespace argo-rollouts get deployment argo-rollouts --output jsonpath='{.spec.replicas}')" = 0 ]; then
    kubectl --namespace argo-rollouts scale deployment argo-rollouts --replicas=1 >/dev/null
    kubectl --namespace argo-rollouts rollout status deployment argo-rollouts --timeout=120s >/dev/null
  fi
  # Flyway keeps the version as its file names it: V045_1 is 045.1.
  rehearsal_version=$(last_migration).1
  migration=$(psql_cluster -c "select description from public.flyway_schema_history where version = '$rehearsal_version'")
  case "$migration" in
    *expand*)
      psql_cluster -c "alter table ledger.entries drop column if exists rehearsal_note"
      psql_cluster -c "delete from public.flyway_schema_history where version = '$rehearsal_version'"
      echo "the rehearsal's migration ($migration) taken back out of the cluster's database"
      ;;
    *contract*)
      psql_cluster -c "alter table ledger.entries rename column summary to description"
      psql_cluster -c "delete from public.flyway_schema_history where version = '$rehearsal_version'"
      echo "the rehearsal's migration ($migration) taken back out of the cluster's database"
      ;;
  esac
  if [ "$(serving_tag)" != "$start" ]; then
    VERSION=$start sh deploy/cluster/versions.sh change
  elif [ -n "${bitten:-}" ]; then
    TF_VAR_images_tag=$start
    export TF_VAR_images_tag
    terraform apply -input=false -auto-approve -compact-warnings -no-color > "$reports/restore-apply.txt" 2>&1 \
      || { tail -n 20 "$reports/restore-apply.txt"; echo "The repository's chart could not be applied again."; return 1; }
    sh deploy/cluster/wait.sh ready 300
  fi
  serving "$start"
  remove_versions
  echo "the cluster as the rehearsal found it: $start serves with the repository's chart, the load ended, the rehearsal's versions removed"
}

# A change that cannot go on (VERSIONS_HALFWAY): its migration fails, the controller is away, or one of its images is
# missing from this machine.
halfway_case() {
  case_began=$(date +%s)
  case "$1" in
    controller)
      kubectl --namespace argo-rollouts scale deployment argo-rollouts --replicas=0 >/dev/null
      kubectl --namespace argo-rollouts wait pods --selector app.kubernetes.io/name=argo-rollouts --for=delete \
        --timeout=60s >/dev/null 2>&1 || { echo "Argo Rollouts' controller did not stop in 60 s." >&2; return 1; }
      say "  Argo Rollouts' controller is away (its deployment scaled to 0)"
      ;;
    image)
      docker image rm payments-ledger-simulator:rehearsal-plain >/dev/null
      say "  this machine lacks the simulator's image of the version (payments-ledger-simulator:rehearsal-plain removed)"
      ;;
  esac
  change halfway env CLUSTER_IMAGES="rehearsal-$halfway_version" sh deploy/cluster/versions.sh change
  if [ "$1" = controller ]; then
    kubectl --namespace argo-rollouts scale deployment argo-rollouts --replicas=1 >/dev/null
    kubectl --namespace argo-rollouts rollout status deployment argo-rollouts --timeout=120s >/dev/null
    say "  Argo Rollouts' controller runs again"
  fi
  case_ended=$(date +%s)
  check halfway-change halfway_change "$1"
  check halfway-serving halfway_serving "$1"
}

# The change ended with 2 (it could not go on), and said what happened.
halfway_change() {
  code=$(code_of halfway)
  case "$1" in
    migration) said="Terraform could not apply" then_said="serves, as before the change" ;;
    controller) said="did not take the change in" then_said="serves, as before the change" ;;
    image) said="is not in this machine's Docker" then_said="nothing changed" ;;
  esac
  out=$reports/halfway-change.out
  [ "$code" = 2 ] || { tail -n 25 "$out"; echo "The change ended with $code, not 2 (it could not go on)."; return 1; }
  grep -q "$said" "$out" || { cat "$out"; echo "The change did not say what happened ($said)."; return 1; }
  grep -q "$then_said" "$out" || { cat "$out"; echo "The change did not say that $start serves ($then_said)."; return 1; }
  if grep -q "could not apply $start again" "$out"; then cat "$out"; echo "The return to $start failed."; return 1; fi
  cat "$out"
  echo "the change ended with 2 and said: $(grep -m 1 "$said" "$out" | sed 's/^ *//') … $(grep -m 1 "$then_said" "$out" | sed 's/^ *//')"
}

# The version before serves as it did, every Rollout healthy on it, Terraform declares it, and a failed migration left
# no trace in the schema.
halfway_serving() {
  deadline=$(($(date +%s) + 120))
  while [ -n "$(unsettled)" ]; do
    [ "$(date +%s)" -lt "$deadline" ] || { echo "The Rollouts did not settle in 2 min:"; unsettled; return 1; }
    sleep 2
  done
  serving "$start" || return 1
  [ "$(serving_tag)" = "$start" ] || { echo "Terraform declares $(serving_tag), not $start."; return 1; }
  schema=""
  if [ "$1" = migration ]; then
    rehearsal_version=$(last_migration).1
    recorded=$(psql_cluster -c "select count(*) from public.flyway_schema_history where version = '$rehearsal_version'")
    [ "$recorded" = 0 ] || { echo "The failed migration $rehearsal_version is in the schema's history."; return 1; }
    schema=", and the failed migration left the schema and its history as they were"
  fi
  echo "$start serves as before the change, every Rollout healthy on it, and Terraform declares it$schema"
}

single_finish() {
  trap - EXIT INT TERM
  check restore restore
  rm -rf "$session" "$CLUSTER_DIR/bite"
}

if [ "${1:-}" = check ]; then
  shift
  mkdir -p "$reports"
  : > "$summary"
  for name in "$@"; do check "$name" "$name"; done
  [ -z "$failed" ]
  exit
fi

rm -rf "$reports" "$session"
mkdir -p "$reports" "$marks"
: > "$summary"
started=$(date +%s)

if [ -n "${VERSIONS_HALFWAY:-}" ]; then
  case "$VERSIONS_HALFWAY" in
    migration) halfway_version=broken ;;
    controller | image) halfway_version=plain ;;
    *) echo "VERSIONS_HALFWAY is migration, controller or image, not $VERSIONS_HALFWAY." >&2; exit 2 ;;
  esac
  ready_for_a_case
  start=$(serving_tag)
  trap single_finish EXIT
  trap 'exit 130' INT TERM
  say "A change of version that cannot go on ($VERSIONS_HALFWAY), on the cluster that is up ($start serving):"
  check versions versions "$halfway_version"
  [ -z "$failed" ] || exit 1
  halfway_case "$VERSIONS_HALFWAY" || failed="$failed halfway"
  single_finish
  if [ -n "$failed" ]; then
    say "make test-versions VERSIONS_HALFWAY=$VERSIONS_HALFWAY: failed in$failed, after $(($(date +%s) - started)) s. The reports are in $reports."
    exit 1
  fi
  say "make test-versions VERSIONS_HALFWAY=$VERSIONS_HALFWAY: every check passed in $(($(date +%s) - started)) s, and the cluster is as it was."
  exit 0
fi

if [ -n "${VERSIONS_BITE:-}" ] || [ -n "${VERSIONS_CASE:-}" ]; then
  bite=${VERSIONS_BITE:-}
  case "$bite" in
    "") the_case=$VERSIONS_CASE case_version=$(name_of_case "$VERSIONS_CASE") expected="" ;;
    no-before) the_case=b case_version=slow expected=b-entrance ;;
    no-after) the_case=c case_version=entrance expected=c-change ;;
    always-true) the_case=b case_version=slow expected=b-entrance ;;
    migration) the_case=a case_version=contract expected=a-schema ;;
    *) echo "VERSIONS_BITE is no-before, no-after, always-true or migration, not $bite." >&2; exit 2 ;;
  esac
  [ -n "$case_version" ] || { echo "VERSIONS_CASE is a, b or c, not $VERSIONS_CASE." >&2; exit 2; }
  ready_for_a_case
  start=$(serving_tag)
  trap single_finish EXIT
  trap 'exit 130' INT TERM
  say "The rehearsal of the changes of version, case ($the_case)${bite:+ with the bite $bite}, on the cluster that is up ($start serving):"
  check versions versions "$case_version"
  [ -z "$failed" ] || exit 1
  if [ "$bite" = no-before ] || [ "$bite" = no-after ] || [ "$bite" = always-true ]; then
    TF_VAR_chart=$(bite_chart "$bite") || { say "  the bite's chart could not be made"; exit 1; }
    export TF_VAR_chart
    bitten=yes
  fi
  check load start_load
  [ -z "$failed" ] || exit 1
  run_case "$the_case" "$case_version"
  single_finish
  if [ -n "$bite" ]; then
    case " $failed " in
      *" $expected "*)
        say "the bite $bite: the check $expected failed, as it must (failed:$failed), in $(($(date +%s) - started)) s"
        case " $failed " in *" restore "*) exit 1 ;; esac
        exit 0
        ;;
    esac
    say "the bite $bite: the check $expected did not fail (failed:${failed:- none}): the rehearsal did not bite"
    exit 1
  fi
  if [ -n "$failed" ]; then
    say "make test-versions VERSIONS_CASE=$the_case: failed in$failed, after $(($(date +%s) - started)) s. The reports are in $reports."
    exit 1
  fi
  say "make test-versions VERSIONS_CASE=$the_case: every check passed in $(($(date +%s) - started)) s, and the cluster is as it was."
  exit 0
fi

# From nothing: no cluster, no development stack.
if cluster_exists; then
  echo "The local cluster is up: the rehearsal starts from nothing and ends with nothing (make cluster-down first), or runs one case on it (VERSIONS_CASE=a|b|c)." >&2
  exit 1
fi
if [ -n "$(docker ps --quiet --filter label=com.docker.compose.project=payments-ledger)" ]; then
  echo "Containers of the compose project payments-ledger are running: make down first. One stack at a time." >&2
  exit 1
fi
machine_state > "$reports/machine-before.txt"
trap whole_finish EXIT
trap 'exit 130' INT TERM
say "The rehearsal of the changes of version on the local cluster, from nothing (cases: $cases):"
# The machine's own speed, before anything else runs on it, and Kafka's first start below (ADR 237).
say "  $(sh deploy/test/runner.sh)"
names=""
for each in $cases; do names="$names $(name_of_case "$each")"; done
check images images
check versions versions $names
[ -z "$failed" ] || exit 1
mkdir -p "$CLUSTER_DIR"
compile_load &
compiling=$!
check up up
touch "$reports/up.ended"
wait "$compiling" || true
[ -z "$failed" ] || exit 1
say "  $(ns logs kafka-0 --timestamps 2>/dev/null | sh deploy/test/runner.sh kafka \
  "$(ns get pod kafka-0 --output 'jsonpath={.status.containerStatuses[0].state.running.startedAt}')")"
check demo demo
check load start_load
[ -z "$failed" ] || exit 1
check policies policies
for each in $cases; do
  run_case "$each"
done
collect_logs
collected=yes
