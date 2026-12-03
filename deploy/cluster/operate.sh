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
#                        replica: a rebuild of the projection runs in one replica, while another would go on applying
#                        events to it.
#   operate.sh demo      loads the synthetic demo data, as make demo does: the people by SQL in the database's pod, the
#                        rest through the API, by the demo's script in a one-off container on the cluster's network,
#                        over the entrance's HTTPS. Safe to repeat.
#   operate.sh logs      follows the logs of every pod of the namespace.
#   operate.sh ps        lists the pods of the namespace.
set -eu
cd "$(dirname "$0")/../.."
. deploy/cluster/env.sh

cluster_exists || { echo "The local cluster is not up: make cluster-up." >&2; exit 1; }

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
  kubectl --namespace "$namespace" exec -i "$pod" --container worker -- "$@"
}

workers() {
  consumer=${1:?usage: operate.sh workers <consumer> <command>...}
  shift
  pods=$(worker_pods "$consumer")
  [ -n "$pods" ] || { echo "No ready worker runs $consumer." >&2; exit 1; }
  for pod in $pods; do
    printf '%s: ' "$pod"
    kubectl --namespace "$namespace" exec -i "$pod" --container worker -- "$@"
    echo
  done
}

single() {
  consumer=${1:?usage: operate.sh single <consumer> <command>...}
  shift
  replicas=$(worker_pods "$consumer" | wc -l | tr -d ' ')
  if [ "$replicas" -gt 1 ]; then
    deployment=$(kubectl --namespace "$namespace" get pod "$(worker_pods "$consumer" | head -n 1)" \
      --output go-template='{{range .metadata.ownerReferences}}{{.name}}{{end}}' | sed 's/-[a-z0-9]*$//')
    scale="$KUBECTL --kubeconfig $KUBECONFIG --context $context --namespace $namespace scale deployment $deployment"
    echo "The worker that runs $consumer has $replicas replicas here, and this runs in one of them while the others go on" >&2
    echo "applying events. Scale it to one first, and back to $replicas once it is done:" >&2
    echo "  $scale --replicas=1" >&2
    echo "  $scale --replicas=$replicas" >&2
    exit 1
  fi
  worker "$consumer" "$@"
}

# The name the node has on the cluster's Docker network, which the entrance's certificate carries for containers there.
entrance_url() {
  echo "https://$node:$node_port"
}

# A one-off container on the cluster's network, hardened as compose's: read-only, no capability, a memory limit, gone
# when it ends.
one_off() {
  docker run --rm --network "$network" --read-only --cap-drop ALL --security-opt no-new-privileges:true \
    --pids-limit 512 --restart no --label "com.iamcesarcuellar.ledger.cluster=$cluster" "$@"
}

pinned() {
  awk -v name="$1" '/^x-base-images:/ { inside = 1; next }
    inside && /^[^ #]/ { exit }
    inside && $1 == name ":" { print $3 }' compose.yaml
}

demo() {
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
  demo) demo ;;
  logs) kubectl --namespace "$namespace" logs --all-containers --prefix --follow --tail 200 --max-log-requests 30 \
          --selector 'app.kubernetes.io/name' ;;
  ps) kubectl --namespace "$namespace" get pods --output wide ;;
  *) echo "usage: operate.sh worker|workers|single <consumer> <command>... | demo | logs | ps" >&2; exit 2 ;;
esac
