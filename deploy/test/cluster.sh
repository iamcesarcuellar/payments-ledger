#!/bin/sh
# make test-cluster (docs/testing.md, ADR 203): the deployment rehearsal on the local cluster, from nothing to nothing, as
# the CI runs it on every change. It builds the images as make up does, brings the environment up with make cluster-up's
# command, checks it, and destroys it with make cluster-down's. Each check runs even when one before it failed, and the
# end names those that failed. The checks, in order:
#   images      the product's images built, as make up builds them, and the chart's tools' image;
#   up          the cluster, this machine's images loaded into it, Terraform applied, every workload waited for;
#   order       both migration jobs ended before the first pod of a service was created;
#   workloads   every workload ready by its probes, none restarted; every container with its limits and a security
#               context that gives it nothing more (no root, no capability, no escalation, a read-only root, seccomp, no
#               account token), and every service's with its probes; every pod of the node limited to 512 processes;
#               the namespace admits only restricted pods, and refuses a privileged one;
#   roles       each service connected to the database as its own role, and none as another;
#   replicas    the movements projection's replicas are one consumer group, between which Kafka splits the partitions;
#   demo        make demo ON=cluster twice, through the entrance: the second load changes nothing;
#   invariants  make invariants ON=cluster: every invariant of every organization of the cluster's database holds;
#   guide       the API guide's examples, as written, against the entrance over HTTPS;
#   https       through the entrance, as a browser on this machine: strict transport on the panel and the API, the
#               cookies Secure under the __Host- prefix, no plain HTTP, the panel's forwarding of the simulator's API and
#               of the API's paths, and the client's address as the API recorded it (the proxy it trusts), a forged
#               X-Forwarded-For not travelling;
#   telemetry   with the observability inside the cluster (CLUSTER_OBSERVABILITY=on, as the CI runs it, ADR 217): one
#               trace of a movement goes from its request through the outbox and Kafka to its consumer, and every
#               objective's series is computed from what the services sent; off, it says so;
#   secrets     no manifest (the objects of the namespace and the release Helm keeps), ConfigMap or container's
#               environment carries the value of a secret;
#   policies    a pod that is none of the product's reaches the entrance, but neither PostgreSQL, Kafka, the API nor the
#               observability's collector; one with the worker's labels reaches PostgreSQL, Kafka, the simulator and the
#               collector, but neither the API nor a private address on the webhooks' ports;
#   guard       the same chart and images, with the example secrets under a Secret of another name and an environment
#               that is not local, never get ready, and say why (ADR 160);
#   budgets     the disruption budgets hold: of the API's two pods, one is evicted, as a node's drain evicts it, and the
#               other's eviction is refused while the first one is away;
#   kills       one pod of each workload killed at once: each comes back by itself, the guide runs again through them,
#               and every invariant holds, the movements projection matching the ledger: the worker's replicas applied
#               no event twice;
#   chaos       one of the chaos experiments, small, to see that their commands run (deploy/chaos/chaos.sh, ADR 268): an
#               instance of the API killed with its relay under a little load through the entrance, after which the money
#               is whole, and every event Kafka confirmed is in it and had one effect;
#   logs        every workload's logs, saved into the reports' folder, carry none of the values the run used (ADR 179);
#   down        everything destroyed, and nothing of the cluster left: no container, network, volume or context, Docker's
#               networks and volumes as they were, and nothing written into this machine's home. It runs last, also
#               when a check failed or the run was interrupted, after the workloads' logs are saved.
# sh deploy/test/cluster.sh check <check>... runs some of the checks against the cluster that is up, without bringing it
# up or down. The reports go to backend/tests/target/cluster, the summary to backend/tests/target/cluster-summary.txt.
set -u
cd "$(dirname "$0")/../.."
# The default form, with the images its first check builds, whatever the shell exported: the blue-green form has its own
# rehearsal (make test-versions, ADR 233).
CLUSTER_BLUE_GREEN=off
export CLUSTER_BLUE_GREEN
unset CLUSTER_IMAGES CLUSTER_ANALYSIS
. deploy/cluster/env.sh

LEDGER_TEST_USER=${LEDGER_TEST_USER:-$(id -u):$(id -g)}
export LEDGER_TEST_USER
reports=$PWD/backend/tests/target/cluster
summary=$PWD/backend/tests/target/cluster-summary.txt
# The values the checks note for the check of the logs (tokens, cookies): apart from the reports, which the CI keeps.
noted=$CLUSTER_DIR/noted
entrance="https://$entrance_host:$entrance_port"
inside="https://$node:$node_port"
authority=$CLUSTER_DIR/authority.crt
kubernetes=${KUBECTL_VERSION#v}
guarded=$namespace-guard
failed=""
collected=""

say() {
  printf '%s\n' "$*" | tee -a "$summary"
}

ns() {
  kubectl --namespace "$namespace" "$@"
}

psql_cluster() {
  ns exec -i postgresql-0 --container postgresql -- psql --quiet --username=ledger --dbname=ledger -At "$@"
}

# An image compose.yaml pins (pinned, deploy/cluster/env.sh) as the node holds it: without its digest (ADR 200).
in_node() {
  pinned "$1" | sed 's/@.*//'
}

# Runs a check with -e, its output into its report, its last line into the summary, with how long it took.
check() {
  name=$1
  shift
  begun=$(date +%s)
  (set -e; "$@") > "$reports/$name.log" 2>&1
  status=$?
  took=$(($(date +%s) - begun))
  if [ "$status" -eq 0 ]; then
    say "  $name: passed in $took s. $(tail -n 1 "$reports/$name.log")"
  else
    say "  $name: FAILED in $took s:"
    tail -n 15 "$reports/$name.log" | sed 's/^/      /' | tee -a "$summary"
    failed="$failed $name"
  fi
}

images() {
  docker compose build api worker simulator web
  docker compose --profile checks build check-helm
  echo "the images of api, worker, simulator and web built as make up builds them, and the chart's tools' image"
}

up() {
  sh deploy/cluster/up.sh
  echo "the cluster created, this machine's images loaded into it, Terraform applied and every workload ready by its probes"
}

order() {
  jobs=$(ns get jobs --selector app.kubernetes.io/component=migration \
    --output go-template='{{range .items}}{{.metadata.name}} {{or .status.completionTime "unfinished"}}{{"\n"}}{{end}}')
  echo "$jobs"
  [ "$(echo "$jobs" | awk '$2 ~ /^[0-9]/' | wc -l)" -eq 2 ] || { echo "Both migration jobs must have ended."; return 1; }
  ended=$(echo "$jobs" | awk '{ print $2 }' | sort | tail -n 1)
  first=$(ns get pods --selector 'app.kubernetes.io/component in (api,worker,web,simulator)' \
    --output go-template='{{range .items}}{{.metadata.creationTimestamp}} {{.metadata.name}}{{"\n"}}{{end}}' | sort | head -n 1)
  [ -n "$first" ] || { echo "No pod of a service was found."; return 1; }
  if [ "$(printf '%s\n%s\n' "$ended" "${first%% *}" | sort | head -n 1)" = "$ended" ]; then
    echo "both migrations ended by $ended; the first pod of a service, ${first#* }, was created at ${first%% *}"
  else
    echo "A service's pod, ${first#* }, was created at ${first%% *}, before the migrations ended at $ended."
    return 1
  fi
}

workloads() {
  sh deploy/cluster/wait.sh ready 5
  enforced=$(kubectl get namespace "$namespace" \
    --output go-template='{{index .metadata.labels "pod-security.kubernetes.io/enforce"}}')
  [ "$enforced" = restricted ] || { echo "The namespace enforces '$enforced', not restricted."; return 1; }
  if ns run rehearsal-privileged --image="$(in_node postgres)" --image-pull-policy=Never --restart=Never \
    --privileged --dry-run=server --command -- true > "$reports/privileged.txt" 2>&1; then
    echo "The namespace admitted a privileged pod."
    return 1
  fi
  grep -q 'violates PodSecurity "restricted' "$reports/privileged.txt" \
    || { echo "A privileged pod was refused, but not by Pod Security:"; cat "$reports/privileged.txt"; return 1; }
  # compose's pids_limit, here the kubelet's (ADR 195): the cgroup of every pod of the node holds 512 processes at most.
  pids=$(docker exec "$node" sh -c 'find /sys/fs/cgroup -type d -name "kubelet-kubepods*-pod*.slice" -exec cat {}/pids.max \;')
  limited=$(echo "$pids" | grep -cx 512 || true)
  if [ "$limited" -eq 0 ] || [ -n "$(echo "$pids" | grep -vx 512 || true)" ]; then
    echo "Not every pod of the node is limited to 512 processes: $(echo "$pids" | sort | uniq -c | tr '\n' ' ')"
    return 1
  fi
  # The probes' timings, and the start of the services side by side once the migrations ended: every container started
  # at its first try (the API and the worker start together here; in compose the worker waits for the API).
  restarted=$(ns get pods --output go-template='{{range .items}}{{$pod := .metadata.name}}{{range .status.containerStatuses}}{{if gt .restartCount 0}}{{$pod}}/{{.name}} restarted {{.restartCount}} times; {{end}}{{end}}{{end}}')
  [ -z "$restarted" ] || { echo "Containers that did not stay up at their first start: $restarted"; return 1; }
  ns get pods --output go-template='{{range .items}}{{$pod := .}}{{range .spec.containers}}{{$pod.metadata.name}}/{{.name}} phase={{$pod.status.phase}} readiness={{if .readinessProbe}}yes{{else}}no{{end}} liveness={{if .livenessProbe}}yes{{else}}no{{end}} cpu={{with .resources.limits}}{{.cpu}}{{end}} memory={{with .resources.limits}}{{.memory}}{{end}} requested={{with .resources.requests}}{{.memory}}{{end}}{{with .securityContext}} escalation={{.allowPrivilegeEscalation}} readonly={{.readOnlyRootFilesystem}} privileged={{.privileged}} drop={{with .capabilities}}{{.drop}}{{end}} nonroot={{.runAsNonRoot}} seccomp={{with .seccompProfile}}{{.type}}{{end}}{{end}} podnonroot={{with $pod.spec.securityContext}}{{.runAsNonRoot}}{{end}} podseccomp={{with $pod.spec.securityContext}}{{with .seccompProfile}}{{.type}}{{end}}{{end}} token={{$pod.spec.automountServiceAccountToken}} hostnetwork={{$pod.spec.hostNetwork}}{{"\n"}}{{end}}{{end}}' \
    > "$reports/containers.txt"
  cat "$reports/containers.txt"
  awk -v limited="$limited" '
    function value(name,   i) {
      for (i = 2; i <= NF; i++) if (index($i, name "=") == 1) return substr($i, length(name) + 2)
      return ""
    }
    {
      problems = ""
      job = value("phase") == "Succeeded"
      if (!job && value("readiness") != "yes") problems = problems " no readiness probe;"
      if (!job && value("liveness") != "yes") problems = problems " no liveness probe;"
      if (value("cpu") == "" || value("memory") == "") problems = problems " no limit of CPU or memory;"
      if (value("requested") != value("memory")) problems = problems " the memory it requests is not its limit;"
      if (value("escalation") != "false") problems = problems " may escalate its privileges;"
      if (value("readonly") != "true") problems = problems " writes its root file system;"
      if (value("privileged") == "true") problems = problems " privileged;"
      if (value("drop") != "[ALL]") problems = problems " keeps capabilities;"
      if (value("nonroot") != "true" && value("podnonroot") != "true") problems = problems " may run as root;"
      if (value("seccomp") != "RuntimeDefault" && value("podseccomp") != "RuntimeDefault") problems = problems " no seccomp profile;"
      if (value("token") != "false") problems = problems " mounts a service account token;"
      if (value("hostnetwork") == "true") problems = problems " on the node network;"
      if (problems != "") { print "  " $1 ":" problems; bad++ }
      containers++
      if (job) jobs++
    }
    END {
      if (bad > 0) { print bad " containers run with more than they need"; exit 1 }
      if (containers == 0) { print "no container found"; exit 1 }
      print "every workload ready, none restarted; " containers " containers (" jobs + 0 " of the migration jobs), each with its limits, no root, no capability, no escalation, a read-only root, seccomp and no account token, every service with its probes; the " limited " pods of the node limited to 512 processes; the namespace enforces restricted and refused a privileged pod"
    }' "$reports/containers.txt"
}

roles() {
  ns get pods --field-selector status.phase=Running \
    --output go-template='{{range .items}}{{.status.podIP}} {{index .metadata.labels "app.kubernetes.io/component"}} {{.metadata.name}}{{"\n"}}{{end}}' \
    > "$reports/pods.txt"
  psql_cluster -F ' ' -c "SELECT host(client_addr), usename, count(*) FROM pg_stat_activity
    WHERE backend_type = 'client backend' AND client_addr IS NOT NULL GROUP BY 1, 2 ORDER BY 1, 2" > "$reports/connections.txt"
  cat "$reports/connections.txt"
  awk '
    BEGIN { expected["api"] = "ledger_api"; expected["worker"] = "ledger_worker"; expected["simulator"] = "rail_simulator" }
    FILENAME ~ /pods/ { component[$1] = $2; name[$1] = $3; if ($2 in expected) services[$3] = $2; next }
    {
      who = ($1 in component) ? component[$1] : "outside"
      if (!(who in expected) || expected[who] != $2) {
        print "  " $1 " (" (($1 in name) ? name[$1] : "not a pod of the namespace") ") connects as " $2
        bad++
      } else connected[name[$1]] = 1
    }
    END {
      for (pod in services) if (!(pod in connected)) { print "  " pod " has no connection as " expected[services[pod]]; bad++ }
      if (bad > 0) exit 1
      for (pod in connected) count++
      print count " pods of the services connected to the database, each as its own role (ledger_api, ledger_worker, rail_simulator), none as another"
    }' "$reports/pods.txt" "$reports/connections.txt"
}

# The movements projection's replicas (values-local.yaml): members of one consumer group, between which Kafka splits the
# partitions of its topics, none left idle. Kafka's own tool describes the group, from a pod of its own with the worker's
# labels, which the network policies let reach Kafka.
replicas() {
  selector=$(ns get deployment payments-ledger-worker \
    --output go-template='{{range $name, $value := .spec.selector.matchLabels}}{{$name}}={{$value}},{{end}}')
  ns get pods --selector "${selector%,}" --field-selector status.phase=Running \
    --output go-template='{{range .items}}{{.status.podIP}} {{.metadata.name}}{{"\n"}}{{end}}' > "$reports/projection-pods.txt"
  pod_run rehearsal-group <<EOF
apiVersion: v1
kind: Pod
metadata:
  name: rehearsal-group
  labels:
$(worker_labels)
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
    - name: describe
      image: $(in_node kafka)
      imagePullPolicy: Never
      command: ["/opt/kafka/bin/kafka-consumer-groups.sh"]
      args: ["--bootstrap-server", "kafka:9092", "--describe", "--group", "ledger.movements-projection", "--members", "--verbose"]
      env:
        - name: KAFKA_HEAP_OPTS
          value: -Xmx128m
        - name: LOG_DIR
          value: /tmp
      resources:
        requests:
          cpu: 500m
          memory: 384Mi
        limits:
          cpu: "1"
          memory: 384Mi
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
  awk '
    FILENAME ~ /projection-pods/ { pod[$1] = $2; replicas++; next }
    $1 == "GROUP" { for (i = 1; i <= NF; i++) { if ($i == "HOST") host = i; if ($i == "#PARTITIONS") count = i } next }
    host && $1 == "ledger.movements-projection" {
      address = $host
      sub(/^\//, "", address)
      members++
      if (!(address in pod)) { print "  a member at " address " is no pod of the worker"; bad++ }
      else if ($count + 0 == 0) { print "  " pod[address] " holds no partition"; bad++ }
      else { held = held " " pod[address] " holds " $count ","; total += $count }
    }
    END {
      if (members != replicas) { print "The group has " members + 0 " members; the worker, " replicas + 0 " replicas."; bad++ }
      if (bad > 0) exit 1
      sub(/,$/, "", held)
      print "the movements projection'"'"'s " replicas " replicas are one consumer group that shares the " total " partitions of its topics, none idle:" held
    }' "$reports/projection-pods.txt" "$reports/rehearsal-group.txt"
}

fingerprint() {
  psql_cluster < deploy/test/demo-fingerprint.sql
}

demo() {
  make --no-print-directory demo ON=cluster
  first=$(fingerprint)
  make --no-print-directory demo ON=cluster
  second=$(fingerprint)
  if [ -z "$first" ] || [ "$first" != "$second" ]; then
    echo "The demo data changed when loaded again: $first | $second"
    return 1
  fi
  echo "make demo ON=cluster twice, through the entrance; the second load changed nothing: $first"
}

# make invariants ON=cluster, again while a rule cannot be evaluated yet (the projection catching up), at most three
# minutes; a rule that fails fails at once.
invariants() {
  deadline=$(($(date +%s) + 180))
  while :; do
    out=$(make --no-print-directory invariants ON=cluster 2>&1) || true
    case "$out" in
      *'"ok":true'*'"rulesNotEvaluable":0,'*'"organizationsBusy":0,'*)
        echo "$out"
        echo "make invariants ON=cluster: every invariant of the $(echo "$out" | sed -n 's/.*"organizations":\([0-9]*\).*/\1/p') organizations of the cluster's database holds, none left unevaluated"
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

# The guide's examples from a container on the cluster's network, through the entrance under the node's name, which its
# certificate carries; the token the guide creates is noted for the check of the logs.
guide_run() {
  status=0
  out=$(one_off --memory 64m --memory-swap 64m --user "$LEDGER_TEST_USER" --tmpfs /work --workdir /guide \
    --env GUIDE_API="$inside/api/v1" --env GUIDE_TARGET="the local cluster's entrance, over HTTPS" \
    --env CURL_CA_BUNDLE=/guide/authority.crt \
    --volume "$PWD/docs/api/README.md:/guide/README.md:ro" \
    --volume "$PWD/deploy/test/api-guide.sh:/guide/api-guide.sh:ro" \
    --volume "$authority:/guide/authority.crt:ro" \
    --entrypoint sh "$(pinned curl)" /guide/api-guide.sh /guide/README.md 2>&1) || status=$?
  echo "$out" | grep -o 'plt_[A-Za-z0-9_-]*' | sort -u > "$noted/guide-$1.txt" || true
  # The reports, which the CI keeps, carry no token: each is noted apart, for the check of the logs.
  echo "$out" | sed 's/plt_[A-Za-z0-9_-]*/plt_<token>/g'
  return $status
}

guide() {
  guide_run first
}

# The panel's own forwarding of the API's paths, which the entrance does not take (it sends them to the API itself), as
# an entrance to the panel alone would: asked through a port of this machine that kubectl forwards to a pod of the
# panel. Prints the answer's status. kubectl is started as a program, not through its function, so that it is the
# process stopped at the end.
panel_api() {
  "$KUBECTL" --kubeconfig "$KUBECONFIG" --context "$context" --namespace "$namespace" \
    port-forward deployment/payments-ledger-web :8080 > "$reports/https/forward.txt" 2>&1 &
  forward=$!
  port=""
  deadline=$(($(date +%s) + 20))
  while [ -z "$port" ] && [ "$(date +%s)" -lt "$deadline" ]; do
    port=$(sed -n 's/^Forwarding from 127\.0\.0\.1:\([0-9]*\) .*/\1/p' "$reports/https/forward.txt")
    [ -n "$port" ] || sleep 1
  done
  code=none
  if [ -n "$port" ]; then
    code=$(curl --silent --max-time 10 --output /dev/null --write-out '%{http_code}' "http://127.0.0.1:$port/api/v1/auth/csrf" || true)
  fi
  kill "$forward" 2>/dev/null || true
  wait "$forward" 2>/dev/null || true
  echo "$code"
}

# The lines of an answer's headers, without their ends of line, their names in lower case.
headers() {
  tr -d '\r' < "$1" | awk 'BEGIN { FS = OFS = ": " } NF > 1 { $1 = tolower($1) } { print }'
}

https() {
  # The answers carry the cookies' values: they are read in a folder of the cluster's own, and only their headers
  # without the values go to the reports, which the CI keeps.
  work=$(mktemp -d)
  mkdir -p "$reports/https"
  set -- --silent --show-error --max-time 20 --cacert "$authority"
  curl "$@" --dump-header "$work/panel.txt" --output /dev/null "$entrance/"
  curl "$@" --dump-header "$work/csrf.txt" --output /dev/null --cookie-jar "$work/jar" "$entrance/api/v1/auth/csrf"
  token=$(awk '$6 ~ /XSRF-TOKEN$/ { print $7 }' "$work/jar")
  # A client that says it is someone else: the entrance passes on only the address that reached it.
  curl "$@" --dump-header "$work/login.txt" --output /dev/null --cookie "$work/jar" --cookie-jar "$work/jar" \
    --header "X-XSRF-TOKEN: $token" --header 'Content-Type: application/json' --header 'X-Forwarded-For: 203.0.113.7' \
    --data '{"email":"demo@example.com","password":"password"}' "$entrance/api/v1/auth/login"
  plain=$(curl --silent --max-time 10 --output /dev/null --write-out '%{http_code}' "http://$entrance_host:$entrance_port/" || true)
  # The panel's own forwarding, through its resolver, of the simulator's API (its Simulator section) and of the API's
  # paths, to each Service by its full name (ADR 190).
  simulator=$(curl "$@" --output /dev/null --write-out '%{http_code}' "$entrance/simulator/api/v1/transfers")
  panel_forward=$(panel_api)
  awk '$6 ~ /^__Host-/ { print $7 }' "$work/jar" > "$noted/https.txt"
  rm -f "$work/jar"
  for answer in panel csrf login; do headers "$work/$answer.txt" > "$work/$answer.headers"; done
  sed 's/=[^;]*;/=<value>;/' "$work/csrf.headers" "$work/login.headers" | grep '^set-cookie' || true
  result=0
  grep -q '^strict-transport-security: max-age=31536000' "$work/panel.headers" \
    || { echo "The panel's answer over HTTPS carries no strict transport."; result=1; }
  grep -q '^strict-transport-security: max-age=31536000' "$work/csrf.headers" \
    || { echo "The API's answer over HTTPS carries no strict transport: the API did not see the request as HTTPS."; result=1; }
  grep -qE '^set-cookie: __Host-XSRF-TOKEN=[^;]+; Path=/; Secure; SameSite=Strict' "$work/csrf.headers" \
    || { echo "The CSRF cookie is not Secure under the __Host- prefix."; result=1; }
  session=$(grep -E '^set-cookie: __Host-ledger_session=' "$work/login.headers" || true)
  case "$session" in
    *Secure*HttpOnly* | *HttpOnly*Secure*) ;;
    *) echo "The session cookie is not Secure and HttpOnly under the __Host- prefix: $session" | sed 's/=[^;]*;/=<value>;/'; result=1 ;;
  esac
  if grep -qi '^set-cookie:.*domain=' "$work/csrf.headers" "$work/login.headers"; then
    echo "A cookie names a domain, which the __Host- prefix forbids."
    result=1
  fi
  case "$plain" in
    2* | 3*) echo "Plain HTTP on the entrance's port answered $plain."; result=1 ;;
  esac
  [ "$simulator" = 200 ] || { echo "The panel did not forward the simulator's API: $simulator."; result=1; }
  # The API's /auth/csrf answers 204, with the cookie.
  [ "$panel_forward" = 204 ] || { echo "The panel did not forward the API's paths: $panel_forward."; result=1; }
  # The sign-in's address, as the API recorded it (ADR 181): this machine, as the cluster's network sees it.
  gateway=$(docker network inspect "$network" --format '{{range .IPAM.Config}}{{.Gateway}}{{end}}')
  seen=$(psql_cluster -c "SELECT host(address) FROM identity.security_events WHERE kind = 'signed_in' ORDER BY id DESC LIMIT 1")
  if [ "$seen" != "$gateway" ]; then
    echo "The API recorded the sign-in from '$seen', not from this machine ($gateway, the gateway of $network)."
    result=1
  fi
  for answer in panel csrf login; do
    sed '/^set-cookie:/ s/=[^;]*;/=<value>;/' "$work/$answer.headers" > "$reports/https/$answer.headers"
  done
  rm -rf "$work"
  [ "$result" -eq 0 ] || return 1
  echo "over HTTPS: strict transport on the panel and the API; both cookies Secure under __Host-, the session's HttpOnly; plain HTTP refused ($plain); the panel forwarding the simulator's API and the API's paths; the sign-in recorded from $seen, this machine, not from the forged 203.0.113.7"
}

# The observability inside the cluster (ADR 217), read through ports of this machine that kubectl forwards to its
# Service: Tempo's API, then Prometheus's. A trace is looked for among the last movements a consumer applied (the demo's
# and the guide's), until one is complete: the request to the API, the relay's publication and the worker's consumption.
# Then the series of every objective. Each is asked for every five seconds, within a limit, and the failure names what
# did not arrive.
observability=observability
telemetry() {
  if [ "${TF_VAR_observability:-false}" != true ]; then
    echo "the observability is off in this rehearsal (CLUSTER_OBSERVABILITY=on brings it up): nothing to check"
    return 0
  fi
  mkdir -p "$reports/telemetry"
  "$KUBECTL" --kubeconfig "$KUBECONFIG" --context "$context" --namespace "$observability" \
    port-forward service/observability :3200 :9090 > "$reports/telemetry/forward.txt" 2>&1 &
  forward=$!
  tempo=""
  prometheus=""
  deadline=$(($(date +%s) + 20))
  while { [ -z "$tempo" ] || [ -z "$prometheus" ]; } && [ "$(date +%s)" -lt "$deadline" ]; do
    tempo=$(sed -n 's/^Forwarding from 127\.0\.0\.1:\([0-9]*\) -> 3200$/\1/p' "$reports/telemetry/forward.txt")
    prometheus=$(sed -n 's/^Forwarding from 127\.0\.0\.1:\([0-9]*\) -> 9090$/\1/p' "$reports/telemetry/forward.txt")
    [ -n "$tempo" ] && [ -n "$prometheus" ] || sleep 1
  done
  result=0
  if [ -z "$tempo" ] || [ -z "$prometheus" ]; then
    echo "kubectl did not forward the observability's Tempo and Prometheus in 20 s: $(cat "$reports/telemetry/forward.txt")"
    result=1
  fi
  found=""
  if [ "$result" -eq 0 ]; then
    deadline=$(($(date +%s) + 120))
    while [ -z "$found" ] && [ "$(date +%s)" -lt "$deadline" ]; do
      for traceparent in $(psql_cluster -c "SELECT o.traceparent FROM common.outbox o
          JOIN common.inbox i ON i.event_id = o.event_id AND i.consumer = 'movements-projection'
          WHERE o.topic = 'ledger.movements.v1' AND o.traceparent IS NOT NULL ORDER BY i.processed_at DESC LIMIT 20"); do
        trace=$(echo "$traceparent" | cut -d- -f2)
        curl --silent --max-time 10 --output "$reports/telemetry/trace.json" "http://127.0.0.1:$tempo/api/v2/traces/$trace" \
          || continue
        if grep -q 'SPAN_KIND_SERVER' "$reports/telemetry/trace.json" \
            && grep -q 'SPAN_KIND_PRODUCER' "$reports/telemetry/trace.json" \
            && grep -q 'SPAN_KIND_CONSUMER' "$reports/telemetry/trace.json" \
            && grep -q '"name":"publish ledger.movements.v1"' "$reports/telemetry/trace.json" \
            && grep -q '"name":"process ledger.movements.v1"' "$reports/telemetry/trace.json" \
            && grep -q '"stringValue":"ledger-api"' "$reports/telemetry/trace.json" \
            && grep -q '"stringValue":"ledger-worker"' "$reports/telemetry/trace.json"; then
          found=$trace
          break
        fi
      done
      [ -n "$found" ] || sleep 5
    done
    if [ -z "$found" ]; then
      echo "No trace of the last movements the projection applied reached Tempo whole in 120 s: a request of the API, the relay's \"publish ledger.movements.v1\" and the worker's \"process ledger.movements.v1\"."
      result=1
    fi
  fi
  objectives=""
  if [ "$result" -eq 0 ]; then
    # Every objective's indicator is recorded, and the measures they are computed from all arrived: the requests that
    # move money with their buckets, the delay of delivery, and the system's health.
    deadline=$(($(date +%s) + 120))
    missing=objectives
    while [ -n "$missing" ] && [ "$(date +%s)" -lt "$deadline" ]; do
      missing=""
      for query in 'count(count by (slo) (slo:events:rate1m)) == 5' \
          'count(http_server_request_duration_seconds_bucket{http_request_method="POST",le="0.5"}) > 0' \
          'count(ledger_events_delivery_delay_seconds_bucket{le="30"}) > 0' \
          'count(ledger_health_state{part="job"}) > 0'; do
        answer=$(curl --silent --max-time 10 --get "http://127.0.0.1:$prometheus/api/v1/query" --data-urlencode "query=$query" || true)
        echo "$answer" | grep -q '"result":\[{' || missing="$missing [$query]"
      done
      [ -z "$missing" ] || sleep 5
    done
    if [ -n "$missing" ]; then
      echo "Prometheus in the cluster did not answer, in 120 s:$missing"
      result=1
    fi
    objectives=$(curl --silent --max-time 10 --get "http://127.0.0.1:$prometheus/api/v1/query" \
      --data-urlencode 'query=count by (slo) (slo:events:rate1m)' | grep -o '"slo":"[a-z-]*"' | cut -d'"' -f4 | tr '\n' ' ')
  fi
  kill "$forward" 2>/dev/null || true
  wait "$forward" 2>/dev/null || true
  [ "$result" -eq 0 ] || return 1
  echo "inside the cluster: the trace $found went from a request to the API through the outbox and Kafka to the worker; the objectives recorded from what the services sent: $objectives"
}

secrets() {
  values=$(mktemp)
  manifests=$(mktemp)
  # Every value of the Secret the workloads take theirs from; a list of keys also key by key.
  ns get secret "$example_secret" \
    --output go-template='{{range $name, $value := .data}}{{$value | base64decode}}{{"\n"}}{{end}}' \
    | awk '{ print; n = split($0, keys, ","); for (i = 1; i <= n; i++) if (index(keys[i], ":") > 0) print substr(keys[i], index(keys[i], ":") + 1) }' \
    | awk 'length($0) >= 8' | sort -u > "$values"
  [ -s "$values" ] || { echo "No secret value to look for: the check would prove nothing."; rm -f "$values" "$manifests"; return 1; }
  ns get pods,deployments,statefulsets,replicasets,jobs,services,configmaps,serviceaccounts,networkpolicies,poddisruptionbudgets,persistentvolumeclaims \
    --output yaml > "$manifests"
  objects=$(grep -c '^  kind: ' "$manifests")
  # The release Helm keeps holds the manifests it applied and the values it was given.
  release=$(ns get secrets --selector owner=helm,status=deployed --output go-template='{{range .items}}{{.metadata.name}}{{end}}')
  [ -n "$release" ] || { echo "Helm's release was not found."; rm -f "$values" "$manifests"; return 1; }
  ns get secret "$release" --output go-template='{{.data.release | base64decode}}' | base64 -d | gzip -d >> "$manifests"
  # The Secret's name is no secret: it is left out before its values are looked for.
  found=$(sed "s/$example_secret//g" "$manifests" | grep -noF -f "$values" \
    | awk -F: '{ print "  line " $1 ": a secret value of " length($2) " characters" }' || true)
  count=$(wc -l < "$values" | tr -d ' ')
  rm -f "$values" "$manifests"
  if [ -n "$found" ]; then
    echo "The cluster's objects carry secret values:"
    echo "$found"
    return 1
  fi
  echo "none of the $count values of the Secret in the $objects objects of the namespace that are not Secrets (manifests, ConfigMaps, the containers' environments) nor in the release Helm keeps ($release)"
}

# Runs the pod of the namespace that the input describes until it ends, at most two minutes, keeps what it said in the
# reports under its name, and removes it. Fails when it did not end, or ended in failure.
pod_run() {
  pod=$1
  ns delete pod "$pod" --ignore-not-found --wait=true
  ns apply --filename -
  deadline=$(($(date +%s) + 120))
  while :; do
    phase=$(ns get pod "$pod" --output go-template='{{.status.phase}}')
    case "$phase" in
      Succeeded | Failed) break ;;
    esac
    if [ "$(date +%s)" -ge "$deadline" ]; then
      ns describe pod "$pod" | tail -n 15
      ns delete pod "$pod" --wait=false
      echo "The pod $pod did not end within two minutes."
      return 1
    fi
    sleep 2
  done
  ns logs "$pod" > "$reports/$pod.txt" 2>&1 || true
  ns delete pod "$pod" --wait=false
  sed "s/^/$pod: /" "$reports/$pod.txt"
  [ "$phase" = Succeeded ] || { echo "The pod $pod failed."; return 1; }
}

# Asks the cluster to evict a pod of the namespace, as a node's drain asks it: its disruption budget may refuse.
evict() {
  printf '{"apiVersion":"policy/v1","kind":"Eviction","metadata":{"name":"%s","namespace":"%s"}}' "$1" "$namespace" \
    | kubectl create --raw "/api/v1/namespaces/$namespace/pods/$1/eviction" --filename -
}

# The chart's disruption budgets (one unavailable at most, for each service): one pod of the API evicted, a second
# eviction asked at once is refused while the first one's replacement is not ready; then everything is ready again.
budgets() {
  pods=$(ns get pods --selector app.kubernetes.io/component=api --field-selector status.phase=Running \
    --output go-template='{{range .items}}{{if not .metadata.deletionTimestamp}}{{.metadata.name}}{{"\n"}}{{end}}{{end}}')
  first=$(echo "$pods" | sed -n 1p)
  second=$(echo "$pods" | sed -n 2p)
  [ -n "$second" ] || { echo "The API does not run two pods: $pods"; return 1; }
  pod_logs "$first"
  evict "$first"
  if evict "$second" > "$reports/eviction.txt" 2>&1; then
    echo "A second pod of the API, $second, was evicted while the first one was away."
    return 1
  fi
  cat "$reports/eviction.txt"
  grep -q 'disruption budget' "$reports/eviction.txt" \
    || { echo "The second eviction was refused, but not by the API's disruption budget."; return 1; }
  sh deploy/cluster/wait.sh ready 300
  echo "the disruption budgets hold: one pod of the API evicted, the second eviction refused while the first one was away, and every workload ready again"
}

# The labels of the pods the worker's network policy selects, as YAML lines.
worker_labels() {
  ns get networkpolicy payments-ledger-worker \
    --output go-template='{{range $name, $value := .spec.podSelector.matchLabels}}    {{$name}}: {{$value}}{{"\n"}}{{end}}'
}

# A pod of the namespace that only tries to connect to each target in turn (BusyBox's nc, from the PostgreSQL image the
# node holds) and says which it reached. Its labels come as YAML lines.
reach() {
  pod=$1
  labels=$2
  shift 2
  pod_run "$pod" <<EOF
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
    runAsUser: 70
    runAsGroup: 70
    seccompProfile:
      type: RuntimeDefault
  containers:
    - name: probe
      image: $(in_node postgres)
      imagePullPolicy: Never
      command: ["sh", "-c"]
      args:
        - |
          for target in $*; do
            if answer=\$(nc -w 3 "\${target%:*}" "\${target#*:}" < /dev/null 2>&1); then
              echo "\$target open"
            else
              echo "\$target closed \$answer"
            fi
          done
      resources:
        requests:
          cpu: 10m
          memory: 32Mi
        limits:
          cpu: 100m
          memory: 32Mi
      securityContext:
        runAsNonRoot: true
        allowPrivilegeEscalation: false
        readOnlyRootFilesystem: true
        capabilities:
          drop: [ALL]
EOF
}

policies() {
  # With the observability inside the cluster, its collector too: only the product's services may send it telemetry.
  collector=""
  if [ "${TF_VAR_observability:-false}" = true ]; then
    collector=observability.$observability.svc.cluster.local:4318
  fi
  # shellcheck disable=SC2086 # the addresses to reach are separate words on purpose
  reach rehearsal-intruder "    app.kubernetes.io/name: rehearsal-intruder" \
    entrance:8443 postgres:5432 kafka:9092 payments-ledger-api:8080 $collector
  # A pod with the worker's labels, as its network policy selects it: its egress and the database's and Kafka's ingress.
  # shellcheck disable=SC2086 # the addresses to reach are separate words on purpose
  reach rehearsal-worker-alike "$(worker_labels)" postgres:5432 kafka:9092 payments-ledger-simulator:8080 \
    payments-ledger-api:8080 kubernetes.default.svc.cluster.local:443 $collector
  intruder=$(awk '{ printf "%s %s ", $1, $2 }' "$reports/rehearsal-intruder.txt")
  alike=$(awk '{ printf "%s %s ", $1, $2 }' "$reports/rehearsal-worker-alike.txt")
  result=0
  if [ "$intruder" != "entrance:8443 open postgres:5432 closed kafka:9092 closed payments-ledger-api:8080 closed ${collector:+$collector closed }" ]; then
    echo "A pod that is none of the product's reached what the network policies close, or did not reach the entrance."
    result=1
  fi
  if [ "$alike" != "postgres:5432 open kafka:9092 open payments-ledger-simulator:8080 open payments-ledger-api:8080 closed kubernetes.default.svc.cluster.local:443 closed ${collector:+$collector open }" ]; then
    echo "A pod with the worker's labels did not reach what its policy opens, or reached what it closes."
    result=1
  fi
  [ "$result" -eq 0 ] || return 1
  echo "the network policies are enforced: a pod that is none of the product's reached the entrance, but neither PostgreSQL, Kafka, the API${collector:+ nor the observability's collector}; one with the worker's labels reached PostgreSQL, Kafka${collector:+, the collector} and the simulator, but neither the API nor a private address on the webhooks' ports (the cluster's API server)"
}

guard() {
  tag=$(ns get deployment payments-ledger-api --output go-template='{{range .spec.template.spec.containers}}{{.image}}{{end}}')
  tag=${tag##*:}
  # Every Secret the cluster's values name, under one name that does not say it holds examples.
  set --
  for name in $(awk '/^secrets:/ { inside = 1; next } inside && /^[^ ]/ { exit }
    inside && /^  [A-Za-z]+:$/ { sub(":", "", $1); print $1 }' deploy/chart/values-local.yaml); do
    set -- "$@" --set "secrets.$name.name=$guarded-examples"
  done
  mkdir -p target/chart/work "$reports/guard"
  # Its pods ask for little of the node's processor: they only have to start and be refused, beside the product, on a
  # node that may have no more than four cores, as the CI's has. Asking for what the services ask for, the requests of
  # the product, of Kubernetes' own pods and of the guard's services came to 3.95 cores there, which left no room for
  # the migration jobs, created last.
  docker compose --profile checks run --rm -T check-helm template payments-ledger /repository/deploy/chart \
    --namespace "$guarded" --kube-version "$kubernetes" --values /repository/deploy/chart/values-local.yaml \
    --set environment=staging --set "images.tag=$tag" --set api.replicas=1 --set web.replicas=1 \
    --set worker.replicas=1 --set migrations.resources.requests.cpu=50m --set api.resources.requests.cpu=50m \
    --set worker.resources.requests.cpu=50m --set simulator.resources.requests.cpu=50m \
    "$@" > "$reports/guard/drawn.yaml"
  kubectl delete namespace "$guarded" --ignore-not-found --wait=true
  kubectl apply --filename - <<EOF
apiVersion: v1
kind: Namespace
metadata:
  name: $guarded
  labels:
    pod-security.kubernetes.io/enforce: restricted
EOF
  {
    printf 'apiVersion: v1\nkind: Secret\nmetadata:\n  name: %s\n  namespace: %s\ntype: Opaque\ndata:\n' "$guarded-examples" "$guarded"
    ns get secret "$example_secret" --output go-template='{{range $name, $value := .data}}  {{$name}}: {{$value}}{{"\n"}}{{end}}'
  } | kubectl create --filename -
  kubectl --namespace "$guarded" apply --filename "$reports/guard/drawn.yaml"
  # Until both migration jobs failed and every pod of a service was refused at least twice: asked of the cluster, at
  # most three minutes.
  deadline=$(($(date +%s) + 180))
  while :; do
    failures=$(kubectl --namespace "$guarded" get jobs \
      --output go-template='{{range .items}}{{range .status.conditions}}{{if and (eq .type "Failed") (eq .status "True")}}x{{end}}{{end}}{{end}}')
    kubectl --namespace "$guarded" get pods --selector 'app.kubernetes.io/component in (api,worker,simulator)' \
      --output go-template='{{range .items}}{{.metadata.name}}{{range .status.containerStatuses}} {{.restartCount}} {{.ready}}{{end}}{{"\n"}}{{end}}' \
      > "$reports/guard/pods.txt"
    refused=$(awk '$2 >= 1' "$reports/guard/pods.txt" | wc -l | tr -d ' ')
    services=$(wc -l < "$reports/guard/pods.txt" | tr -d ' ')
    if [ "$failures" = xx ] && [ "$services" -ge 5 ] && [ "$refused" = "$services" ]; then
      break
    fi
    if [ "$(date +%s)" -ge "$deadline" ]; then
      cat "$reports/guard/pods.txt"
      # What kept each job's pod from failing, as the cluster says it: its phase and the conditions it has not met.
      kubectl --namespace "$guarded" describe pods > "$reports/guard/described.txt" 2>&1 || true
      kubectl --namespace "$guarded" get pods --selector job-name --output go-template='{{range .items}}{{.metadata.name}} {{.status.phase}}{{range .status.conditions}}{{if eq .status "False"}}; {{.type}}: {{.reason}} {{.message}}{{end}}{{end}}{{"\n"}}{{end}}'
      echo "After three minutes, $(printf '%s' "$failures" | wc -c | tr -d ' ') of the 2 migration jobs had failed and $refused of the $services pods of the services had been refused twice."
      kubectl delete namespace "$guarded" --wait=false
      return 1
    fi
    sleep 3
  done
  cat "$reports/guard/pods.txt"
  result=0
  if awk '$3 == "true"' "$reports/guard/pods.txt" | grep -q .; then
    echo "A service with the example secrets got ready."
    result=1
  fi
  for pod in $(kubectl --namespace "$guarded" get pods --output go-template='{{range .items}}{{.metadata.name}} {{end}}'); do
    kubectl --namespace "$guarded" logs "$pod" --all-containers > "$reports/guard/$pod.log" 2>&1 || true
    kubectl --namespace "$guarded" logs "$pod" --all-containers --previous >> "$reports/guard/$pod.log" 2>/dev/null || true
    case "$pod" in
      *-web-*) continue ;;
      *-migrate-*) said='This program does not run with the example secrets of the repository outside a local stack (LEDGER_ENVIRONMENT is not local)' ;;
      *) said='This service does not start with the example secrets of the repository outside a local stack (ledger.environment is not local)' ;;
    esac
    grep -qF "$said" "$reports/guard/$pod.log" || { echo "$pod did not say why it does not run."; result=1; }
  done
  kubectl delete namespace "$guarded" --wait=false
  [ "$result" -eq 0 ] || return 1
  grep -ho 'This [a-z]* does not [a-z]* with the example secrets of the repository outside a local stack ([^)]*): set your own value for [^"]*' \
    "$reports"/guard/*.log | sort -u | head -n 4
  echo "the chart with the example secrets under another name and environment=staging: both migrations failed and the $services pods of the API, the workers and the simulator were refused, each again, none ready, every one saying why"
}

# Every container's log of a pod, and the one before when it was restarted.
pod_logs() {
  for container in $(ns get pod "$1" --output go-template='{{range .spec.containers}}{{.name}} {{end}}' 2>/dev/null); do
    ns logs "$1" --container "$container" > "$reports/logs/$1.$container.log" 2>&1 || true
    ns logs "$1" --container "$container" --previous > "$reports/logs/$1.$container.previous.log" 2>/dev/null \
      || rm -f "$reports/logs/$1.$container.previous.log"
  done
}

collect_logs() {
  mkdir -p "$reports/logs"
  for pod in $(ns get pods --output go-template='{{range .items}}{{.metadata.name}} {{end}}' 2>/dev/null); do
    pod_logs "$pod"
  done
}

kills() {
  # One pod of each workload: the first of each Deployment and StatefulSet.
  victims=$(ns get pods --field-selector status.phase=Running \
    --output go-template='{{range .items}}{{.metadata.name}} {{.metadata.uid}} {{range .metadata.ownerReferences}}{{.kind}}/{{.name}}{{end}}{{"\n"}}{{end}}' \
    | awk '{ owner = $3; if (owner ~ /^ReplicaSet\//) sub(/-[a-z0-9]+$/, "", owner) }
      owner ~ /^(ReplicaSet|StatefulSet)\// && !(owner in seen) { seen[owner] = 1; print $1, $2 }')
  [ -n "$victims" ] || { echo "No pod to kill."; return 1; }
  for pod in $(echo "$victims" | awk '{ print $1 }'); do pod_logs "$pod"; done
  begun=$(date +%s)
  # shellcheck disable=SC2046 # the pods are separate words on purpose
  ns delete pod $(echo "$victims" | awk '{ print $1 }') --grace-period=1 --wait=false
  # Until every killed pod is gone, asked of the cluster, at most a minute; then until every workload is ready again.
  while :; do
    alive=$(ns get pods --output go-template='{{range .items}}{{.metadata.uid}}{{"\n"}}{{end}}')
    left=""
    for uid in $(echo "$victims" | awk '{ print $2 }'); do
      if echo "$alive" | grep -qx "$uid"; then left="$left $uid"; fi
    done
    [ -n "$left" ] || break
    if [ "$(date +%s)" -ge $((begun + 60)) ]; then
      echo "Killed pods are still there after a minute:$left"
      return 1
    fi
    sleep 1
  done
  sh deploy/cluster/wait.sh ready 300
  back=$(($(date +%s) - begun))
  guide_run again > "$reports/guide-again.log" 2>&1 || { cat "$reports/guide-again.log"; return 1; }
  invariants
  echo "$(echo "$victims" | wc -l | tr -d ' ') pods killed at once, one of each workload: each came back by itself, all ready again in $back s; the guide's examples ran again through them; every invariant holds, the movements projection matching the ledger line by line: the worker's replicas applied no event twice"
}

chaos() {
  result=0
  CHAOS_RUN=rehearsal CHAOS_RATE=10 CHAOS_SECONDS=40 sh deploy/chaos/chaos.sh run relay || result=$?
  # What it saw, but for k6's own summary, which holds the tokens of the load's organizations.
  rm -f "$CLUSTER_DIR"/chaos-ledger-*.json target/chaos/rehearsal/relay/k6.json
  mkdir -p "$reports/chaos"
  cp target/chaos/rehearsal/relay/* "$reports/chaos/" || true
  return "$result"
}

logs() {
  collect_logs
  LOGS_FROM=cluster sh deploy/test/logs.sh "$reports/logs" "$noted"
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

down() {
  sh deploy/cluster/down.sh
  left=$(docker ps --all --quiet --filter "label=com.iamcesarcuellar.ledger.cluster=$cluster")
  [ -z "$left" ] || { echo "Containers of the checks are left: $left"; return 1; }
  machine_state > "$reports/machine-after.txt"
  if ! diff "$reports/machine-before.txt" "$reports/machine-after.txt"; then
    echo "This machine's home or Docker's networks and volumes differ from before the rehearsal (above)."
    return 1
  fi
  written=$(find "$MACHINE_HOME/.kube" "$MACHINE_HOME/.terraform.d" -newer "$reports/machine-before.txt" 2>/dev/null || true)
  [ -z "$written" ] || { echo "Written into this machine's home: $written"; return 1; }
  echo "nothing of the cluster is left: no container, network, volume or context; nothing written into ~/.kube, ~/.terraform.d, ~/.config or ~/.cache; Docker's networks and volumes as they were"
}

# When a check failed, the node's own runtime and kubelet, which load the images and start the pods: a failure before
# any pod ran leaves no workload's log to read.
node_journals() {
  mkdir -p "$reports/node"
  for unit in containerd kubelet; do
    docker exec "$node" journalctl --unit "$unit" --no-pager --output short-iso > "$reports/node/$unit.log" 2>&1 || true
  done
}

finish() {
  trap - EXIT INT TERM
  if [ -z "$collected" ] && cluster_exists; then
    collect_logs
  fi
  if [ -n "$failed" ] && cluster_exists; then
    node_journals
  fi
  check down down
  rm -rf "$noted"
  if [ -n "$failed" ]; then
    say "make test-cluster: failed in$failed, after $(($(date +%s) - started)) s. The reports are in $reports."
    exit 1
  fi
  say "make test-cluster: every check passed in $(($(date +%s) - started)) s, and nothing of the cluster is left."
}

if [ "${1:-}" = check ]; then
  shift
  mkdir -p "$reports/logs" "$noted"
  : > "$summary"
  for name in "$@"; do check "$name" "$name"; done
  [ -z "$failed" ]
  exit
fi

# From nothing: no cluster, no development stack.
if cluster_exists; then
  echo "The local cluster is up: the rehearsal starts from nothing and ends with nothing (make cluster-down first)." >&2
  exit 1
fi
if [ -n "$(docker ps --quiet --filter label=com.docker.compose.project=payments-ledger)" ]; then
  echo "Containers of the compose project payments-ledger are running: make down first. One stack at a time." >&2
  exit 1
fi
rm -rf "$reports" "$noted"
mkdir -p "$reports/logs" "$noted"
: > "$summary"
started=$(date +%s)
machine_state > "$reports/machine-before.txt"
trap finish EXIT
trap 'exit 130' INT TERM
say "The deployment rehearsal on the local cluster, from nothing (kind $KIND_VERSION, Kubernetes $kubernetes, Terraform $TERRAFORM_VERSION):"
# The machine's own speed, before anything else runs on it, and Kafka's first start below (ADR 237).
say "  $(sh deploy/test/runner.sh)"
check images images
[ -z "$failed" ] || exit 1
check up up
[ -z "$failed" ] || exit 1
say "  $(ns logs kafka-0 --timestamps 2>/dev/null | sh deploy/test/runner.sh kafka \
  "$(ns get pod kafka-0 --output 'jsonpath={.status.containerStatuses[0].state.running.startedAt}')")"
for name in order workloads roles replicas demo invariants guide https telemetry secrets policies guard budgets kills chaos; do
  check "$name" "$name"
done
check logs logs
collected=yes
