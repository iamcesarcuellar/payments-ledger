#!/bin/sh
# make cluster-up (docs/operations/cluster.md, ADR 195 to 203): the local environment from nothing, or brought up to
# date when it is up already. Terraform (deploy/terraform/environments/local) creates the cluster, loads the images of
# this machine into it, creates the namespace, PostgreSQL, Kafka, the Secrets and the entrance, and installs the chart,
# whose migration jobs run before any service; then every workload is waited for by its probes. A pod that cannot start
# stops the command at once, named. Ends with the addresses, the synthetic account and the time it took.
set -eu
cd "$(dirname "$0")/../.."
. deploy/cluster/env.sh
require_tools
started=$(date +%s)
# What the cluster refuses or fails from now on stops the command; anything older belongs to an earlier attempt.
WAIT_SINCE=$(date -u +%Y-%m-%dT%H:%M:%SZ)
export WAIT_SINCE

running=$(docker ps --quiet --filter label=com.docker.compose.project=payments-ledger)
if [ -n "$running" ]; then
  echo "Containers of the compose project payments-ledger are running: make down first. One stack at a time." >&2
  exit 1
fi

TF_VAR_images_tag=$(sh deploy/cluster/cluster.sh tag)
export TF_VAR_images_tag

terraform_init
# A cluster deleted without Terraform took with it everything the state describes: the state starts again empty.
if terraform state list 2>/dev/null | grep -qx 'module.cluster.terraform_data.cluster' && ! cluster_exists; then
  echo "  the state describes a cluster that is gone: it starts again empty"
  rm -f "$TF_STATE" "$TF_STATE.backup"
fi

rm -f "$CLUSTER_DIR/failure.txt"
"$TERRAFORM" -chdir="$environment" apply -input=false -auto-approve -compact-warnings -no-color &
apply=$!
sh deploy/cluster/wait.sh watch "$apply" &
watcher=$!
status=0
wait "$apply" || status=$?
kill "$watcher" 2>/dev/null || true
wait "$watcher" 2>/dev/null || true
if [ "$status" -ne 0 ]; then
  [ ! -s "$CLUSTER_DIR/failure.txt" ] || { echo "Stopped because:" >&2; cat "$CLUSTER_DIR/failure.txt" >&2; }
  echo "The local environment did not come up in $(($(date +%s) - started)) s (terraform apply ended with $status). make cluster-down removes what it left." >&2
  exit "$status"
fi

if ! sh deploy/cluster/wait.sh ready "${CLUSTER_READY_SECONDS:-600}"; then
  echo "The local environment did not get ready in $(($(date +%s) - started)) s. make cluster-down removes it." >&2
  exit 1
fi

panel=$(terraform output -raw panel)
api=$(terraform output -raw api)
authority=$(terraform output -raw authority)
echo
echo "The local cluster is up in $(( $(date +%s) - started )) s."
echo "  Panel      $panel"
echo "  API        $api"
echo "  Simulator  $panel/simulator"
echo "  The certificate is signed by the environment's own authority ($authority): the browser warns once."
echo "  Synthetic account, once make demo ON=cluster has loaded the demo data: demo@example.com, password: password"
echo "  kubectl:   $KUBECTL --kubeconfig $KUBECONFIG --context $context --namespace $namespace get pods"
if [ "$TF_VAR_observability" = true ]; then
  echo "  Grafana    http://127.0.0.1:8703, while this runs (ADR 217):"
  echo "             $KUBECTL --kubeconfig $KUBECONFIG --context $context --namespace observability port-forward --address 127.0.0.1 service/observability 8703:3000"
fi
