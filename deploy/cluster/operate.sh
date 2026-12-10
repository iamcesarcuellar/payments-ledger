#!/bin/sh
# The local stack's operations, on the local cluster (make <operation> ON=cluster, docs/operations/cluster.md, ADR
# 203): what compose exec runs in the development stack's containers runs here in the cluster's own pods, through
# kubectl exec, with the same programs of the same images.
#   operate.sh worker <consumer|-> <command>...
#                        runs the command in one ready pod of the worker that runs the consumer (any worker with -).
#   operate.sh workers <consumer|-> <command>...
#                        runs it in every ready pod of that worker, one after the other: a drill lives in the memory of
#                        each replica, and so does what a worker says of its consumers.
#   operate.sh single <consumer> <command>...
#                        runs it in the pod of the worker that runs the consumer, only when that worker runs in one
#                        replica and no change of version is under way: a rebuild of the projection runs in one replica,
#                        while another (a second replica, or the other version's worker during a change) would go on
#                        applying events to it.
#   operate.sh pods <consumer|->
#                        names the ready pods of that worker.
#   operate.sh demo      loads the synthetic demo data, as make demo does: the people by SQL in the database's pod, the
#                        rest through the API, by the demo's script in a one-off container on the cluster's network,
#                        over the entrance's HTTPS. Safe to repeat.
#   operate.sh logs      follows the logs of every pod of the namespace.
#   operate.sh ps        lists the pods of the namespace.
# Each operation says, on its standard error, which pod it runs in and the version of that pod (its images' tag): in the
# blue-green form two versions may run at once (ADR 234).
set -eu
cd "$(dirname "$0")/../.."
. deploy/cluster/env.sh

cluster_exists || { echo "The local cluster is not up: make cluster-up." >&2; exit 1; }

# The version of a pod: its first container's image tag.
version_of_pod() {
  kubectl --namespace "$namespace" get pod "$1" --output go-template='{{range .spec.containers}}{{.image}}{{"\n"}}{{end}}' \
    | head -n 1 | sed 's/@.*//; s/.*://'
}

# The version the entrance's traffic reaches: the API's pods its Service selects, in either form.
serving_api() {
  hash=$(kubectl --namespace "$namespace" get rollout.argoproj.io payments-ledger-api \
    --output go-template='{{with .status.blueGreen}}{{.activeSelector}}{{end}}' 2>/dev/null || true)
  if [ -n "$hash" ]; then
    selector="app.kubernetes.io/component=api,rollouts-pod-template-hash=$hash"
  else
    selector="app.kubernetes.io/component=api"
  fi
  pod=$(kubectl --namespace "$namespace" get pods --selector "$selector" --field-selector status.phase=Running \
    --output go-template='{{range .items}}{{.metadata.name}}{{"\n"}}{{end}}' | head -n 1)
  [ -z "$pod" ] || echo "$(version_of_pod "$pod") (the API's pod $pod)"
}

# The Rollouts of the blue-green form that are not healthy: a change of version under way, or left halfway.
changing() {
  kubectl --namespace "$namespace" get rollouts.argoproj.io --output go-template='{{range .items}}{{$phase := or .status.phase "New"}}{{if ne (printf "%v" .status.observedGeneration) (printf "%v" .metadata.generation)}}{{.metadata.name}} Unseen{{"\n"}}{{else if ne $phase "Healthy"}}{{.metadata.name}} {{$phase}}{{"\n"}}{{end}}{{end}}' 2>/dev/null || true
}

# The kind and name of what owns a pod's ReplicaSet: a Deployment, or a Rollout in the blue-green form.
owner_of() {
  replicaset=$(kubectl --namespace "$namespace" get pod "$1" --output go-template='{{range .metadata.ownerReferences}}{{.name}}{{end}}')
  kubectl --namespace "$namespace" get replicaset "$replicaset" \
    --output go-template='{{range .metadata.ownerReferences}}{{.kind}} {{.name}}{{end}}'
}

# The ready pods of the worker that runs a consumer (every worker with -): a worker given no consumers runs them all.
worker_pods() {
  kubectl --namespace "$namespace" get pods --selector app.kubernetes.io/component=worker \
    --field-selector status.phase=Running --output go-template='{{range .items}}{{$ready := false}}{{range .status.conditions}}{{if and (eq .type "Ready") (eq .status "True")}}{{$ready = true}}{{end}}{{end}}{{if $ready}}{{.metadata.name}} {{range .spec.containers}}{{if eq .name "worker"}}{{range .env}}{{if eq .name "LEDGER_EVENTS_CONSUMERS_NAMES"}}{{.value}}{{end}}{{end}}{{end}}{{end}}{{"\n"}}{{end}}{{end}}' \
    | awk -v consumer="$1" 'consumer == "-" || $2 == "" || ("," $2 ",") ~ ("," consumer ",") { print $1 }'
}

worker() {
  consumer=${1:?usage: operate.sh worker <consumer|-> <command>...}
  shift
  pod=$(worker_pods "$consumer" | head -n 1)
  [ -n "$pod" ] || { echo "No ready worker runs $consumer." >&2; exit 1; }
  echo "on the worker's pod $pod, of the version $(version_of_pod "$pod")" >&2
  kubectl --namespace "$namespace" exec -i "$pod" --container worker -- "$@"
}

workers() {
  consumer=${1:?usage: operate.sh workers <consumer> <command>...}
  shift
  pods=$(worker_pods "$consumer")
  [ -n "$pods" ] || { echo "No ready worker runs $consumer." >&2; exit 1; }
  for pod in $pods; do
    printf '%s (%s): ' "$pod" "$(version_of_pod "$pod")"
    kubectl --namespace "$namespace" exec -i "$pod" --container worker -- "$@"
    echo
  done
}

single() {
  consumer=${1:?usage: operate.sh single <consumer> <command>...}
  shift
  under_way=$(changing)
  if [ -n "$under_way" ]; then
    echo "A change of version is under way, or was left halfway, and the worker of each version would go on applying" >&2
    echo "events while this runs in one of them:" >&2
    echo "$under_way" | sed 's/^/  /' >&2
    echo "make cluster-versions says where it is; this runs once it has ended (docs/operations/versions.md)." >&2
    exit 1
  fi
  replicas=$(worker_pods "$consumer" | wc -l | tr -d ' ')
  if [ "$replicas" -gt 1 ]; then
    # shellcheck disable=SC2046 # the owner's kind and name are separate words on purpose
    set -- $(owner_of "$(worker_pods "$consumer" | head -n 1)")
    case "$1" in
      Rollout) resource=rollout.argoproj.io/$2 ;;
      *) resource=deployment/$2 ;;
    esac
    scale="$KUBECTL --kubeconfig $KUBECONFIG --context $context --namespace $namespace scale $resource"
    echo "The worker that runs $consumer has $replicas replicas here, and this runs in one of them while the others go on" >&2
    echo "applying events. Scale it to one first, and back to $replicas once it is done:" >&2
    echo "  $scale --replicas=1" >&2
    echo "  $scale --replicas=$replicas" >&2
    exit 1
  fi
  worker "$consumer" "$@"
}

demo() {
  echo "through the entrance, to the API of the version $(serving_api)" >&2
  kubectl --namespace "$namespace" exec -i postgresql-0 --container postgresql -- \
    psql --quiet --username=ledger --dbname=ledger < deploy/local/demo-data.sql
  one_off --tmpfs /tmp:size=16m --memory 128m --memory-swap 128m --user node \
    --env LEDGER_PANEL_URL="$(entrance_url)" --env NODE_EXTRA_CA_CERTS=/demo/authority.crt \
    --env LEDGER_SIMULATOR_URL="http://payments-ledger-simulator:8080" \
    --volume "$PWD/deploy/local/demo-data.mjs:/demo/demo-data.mjs:ro" \
    --volume "$CLUSTER_DIR/authority.crt:/demo/authority.crt:ro" \
    "$(pinned node)" node /demo/demo-data.mjs
}

case "${1:-}" in
  worker) shift; worker "$@" ;;
  workers) shift; workers "$@" ;;
  single) shift; single "$@" ;;
  pods) worker_pods "${2:--}" ;;
  demo) demo ;;
  logs) kubectl --namespace "$namespace" logs --all-containers --prefix --follow --tail 200 --max-log-requests 30 \
          --selector 'app.kubernetes.io/name' ;;
  ps) kubectl --namespace "$namespace" get pods --output wide ;;
  *) echo "usage: operate.sh worker|workers|single <consumer> <command>... | pods <consumer> | demo | logs | ps" >&2; exit 2 ;;
esac
