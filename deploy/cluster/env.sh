# What every script of the local cluster shares (ADR 195, 196), sourced from the repository's root: the tools, by their
# pinned versions in LOCALBIN, and the places where they keep what they keep, all inside CLUSTER_DIR (target/cluster,
# which git ignores): their home, the kubeconfig, kubectl's cache, Terraform's data and providers, Helm's settings and
# caches, and the temporary files. Nothing is read from or written to ~/.kube, ~/.terraform.d, ~/.config or ~/.cache,
# no tool checks for a newer version of itself, and every kubectl command names this cluster's context.
# shellcheck shell=sh

LOCALBIN=${LOCALBIN:-$PWD/bin}
CLUSTER_DIR=${CLUSTER_DIR:-$PWD/target/cluster}
. deploy/cluster/tools.env
KIND=$LOCALBIN/kind-$KIND_VERSION
KUBECTL=$LOCALBIN/kubectl-$KUBECTL_VERSION
TERRAFORM=$LOCALBIN/terraform-$TERRAFORM_VERSION

# The cluster, its kubeconfig's context, its node (the control plane's, when it has several) and the Docker network of its
# own.
cluster=payments-ledger
context=kind-$cluster
node=$cluster-control-plane
network=$cluster-cluster
namespace=payments-ledger
# The Secret of the local stack's example values, as the cluster's values name it (ADR 160).
example_secret=$(sed -n 's/^ *name: \(.*-local-only\)$/\1/p' deploy/chart/values-local.yaml | sort -u)
# The entrance (ADR 201): its name and port on this machine, and its port on the node, which a container on the
# cluster's network reaches under the node's name.
entrance_host=payments-ledger.localhost
entrance_port=8704
node_port=30704

# Docker keeps reading this machine's own settings; every other tool gets a home inside the project. MACHINE_HOME is the
# home of the machine's user, which the checks read to show that nothing was written there.
MACHINE_HOME=${MACHINE_HOME:-$HOME}
DOCKER_CONFIG=${DOCKER_CONFIG:-$MACHINE_HOME/.docker}
HOME=$CLUSTER_DIR/home
KUBECONFIG=$CLUSTER_DIR/kubeconfig
KUBECACHEDIR=$CLUSTER_DIR/kube-cache
TMPDIR=$CLUSTER_DIR/tmp
XDG_CONFIG_HOME=$HOME/.config
XDG_CACHE_HOME=$HOME/.cache
XDG_DATA_HOME=$HOME/.local/share
HELM_CONFIG_HOME=$CLUSTER_DIR/helm/config
HELM_CACHE_HOME=$CLUSTER_DIR/helm/cache
HELM_DATA_HOME=$CLUSTER_DIR/helm/data
# Terraform: its working data and its state here, its providers downloaded once into LOCALBIN (shared like the
# programs), no configuration of the machine's, and no check for newer versions.
TF_DATA_DIR=$CLUSTER_DIR/terraform/data
TF_STATE=$CLUSTER_DIR/terraform/terraform.tfstate
TF_PLUGIN_CACHE_DIR=$LOCALBIN/terraform-providers
TF_CLI_CONFIG_FILE=$PWD/deploy/terraform/terraform.rc
TF_IN_AUTOMATION=true
TF_INPUT=false
CHECKPOINT_DISABLE=1
# The local environment's variables (deploy/terraform/environments/local/variables.tf). CLUSTER_OBSERVABILITY=on brings
# the observability container and its Alertmanager up inside the cluster, and the product's telemetry towards them
# (ADR 217); off by default.
TF_VAR_repository=$PWD
TF_VAR_cluster_dir=$CLUSTER_DIR
case "${CLUSTER_OBSERVABILITY:-off}" in
  on) TF_VAR_observability=true ;;
  off) TF_VAR_observability=false ;;
  *) echo "CLUSTER_OBSERVABILITY is on or off, not $CLUSTER_OBSERVABILITY." >&2; exit 1 ;;
esac
# CLUSTER_BLUE_GREEN=on installs Argo Rollouts' controller, from the chart make cluster-tools downloads, and the product
# in the blue-green form of the changes of version (ADR 225, 226), whose analyses ask the observability's Prometheus:
# the observability comes up with it. CLUSTER_ANALYSIS=rehearsal shortens the analyses' windows, as make test-versions
# runs them (ADR 228); their indicators and thresholds stay the same.
case "${CLUSTER_BLUE_GREEN:-off}" in
  on)
    [ "${CLUSTER_OBSERVABILITY:-on}" = on ] \
      || { echo "CLUSTER_BLUE_GREEN=on needs the observability, whose Prometheus its analyses ask: leave CLUSTER_OBSERVABILITY out or on." >&2; exit 1; }
    TF_VAR_observability=true
    TF_VAR_blue_green=true
    ;;
  off) TF_VAR_blue_green=false ;;
  *) echo "CLUSTER_BLUE_GREEN is on or off, not $CLUSTER_BLUE_GREEN." >&2; exit 1 ;;
esac
case "${CLUSTER_ANALYSIS:-operating}" in
  operating | rehearsal) TF_VAR_analysis=${CLUSTER_ANALYSIS:-operating} ;;
  *) echo "CLUSTER_ANALYSIS is operating or rehearsal, not $CLUSTER_ANALYSIS." >&2; exit 1 ;;
esac
TF_VAR_rollouts_chart=$LOCALBIN/argo-rollouts-$ARGO_ROLLOUTS_CHART_VERSION.tgz
TF_VAR_strimzi_chart=$LOCALBIN/strimzi-kafka-operator-helm-3-chart-$STRIMZI_CHART_VERSION.tgz
export MACHINE_HOME DOCKER_CONFIG HOME KUBECONFIG KUBECACHEDIR TMPDIR XDG_CONFIG_HOME XDG_CACHE_HOME XDG_DATA_HOME \
  HELM_CONFIG_HOME HELM_CACHE_HOME HELM_DATA_HOME TF_DATA_DIR TF_PLUGIN_CACHE_DIR TF_CLI_CONFIG_FILE TF_IN_AUTOMATION \
  TF_INPUT CHECKPOINT_DISABLE TF_VAR_repository TF_VAR_cluster_dir TF_VAR_observability TF_VAR_blue_green TF_VAR_analysis \
  TF_VAR_rollouts_chart TF_VAR_strimzi_chart LOCALBIN CLUSTER_DIR
mkdir -p "$HOME" "$KUBECACHEDIR" "$TMPDIR" "$XDG_CONFIG_HOME" "$XDG_CACHE_HOME" "$XDG_DATA_HOME" "$HELM_CONFIG_HOME" \
  "$HELM_CACHE_HOME" "$HELM_DATA_HOME" "$TF_DATA_DIR" "$TF_PLUGIN_CACHE_DIR"

# CLUSTER_NODES=3 makes the cluster of three nodes, and its Kafka of three brokers, one on each, which Strimzi's operator
# runs from the chart make cluster-tools downloads (ADR 262 to 264); one node and one broker by default. A cluster that is
# up has the nodes it has.
case "${CLUSTER_NODES:-1}" in
  1 | 3) TF_VAR_nodes=${CLUSTER_NODES:-1} ;;
  *) echo "CLUSTER_NODES is 1 or 3, not $CLUSTER_NODES." >&2; exit 1 ;;
esac
nodes_up=$(docker ps --all --quiet --filter "label=io.x-k8s.kind.cluster=$cluster" 2>/dev/null | wc -l | tr -d ' ')
case "$nodes_up" in
  1 | 3) TF_VAR_nodes=$nodes_up ;;
esac
export TF_VAR_nodes

# Terraform in the local environment's folder, its state in CLUSTER_DIR.
environment=deploy/terraform/environments/local
terraform() {
  "$TERRAFORM" -chdir="$environment" "$@"
}
terraform_init() {
  terraform init -input=false -lockfile=readonly -backend-config="path=$TF_STATE" >/dev/null
}

# kubectl, always against this cluster's context in this kubeconfig.
kubectl() {
  "$KUBECTL" --kubeconfig "$KUBECONFIG" --context "$context" "$@"
}

# Whether the cluster exists, as kind sees it.
cluster_exists() {
  "$KIND" get clusters 2>/dev/null | grep -qx "$cluster"
}

# The image compose.yaml pins under that name in x-base-images.
pinned() {
  awk -v name="$1" '/^x-base-images:/ { inside = 1; next }
    inside && /^[^ #]/ { exit }
    inside && $1 == name ":" { print $3 }' compose.yaml
}

# The entrance under the name the node has on the cluster's Docker network, which its certificate carries for the
# containers there.
entrance_url() {
  echo "https://$node:$node_port"
}

# A one-off container on the cluster's network, hardened as compose's: read-only, no capability, a memory limit, gone
# when it ends.
one_off() {
  docker run --rm --network "$network" --read-only --cap-drop ALL --security-opt no-new-privileges:true \
    --pids-limit 512 --restart no --label "com.iamcesarcuellar.ledger.cluster=$cluster" "$@"
}

# The tools must be there (make cluster-tools); a missing one is named.
require_tools() {
  for tool in "$KIND" "$KUBECTL" "$TERRAFORM"; do
    [ -x "$tool" ] || { echo "$(basename "$tool") is not in $LOCALBIN: run make cluster-tools." >&2; exit 1; }
  done
  [ "$TF_VAR_blue_green" = false ] || [ -f "$TF_VAR_rollouts_chart" ] \
    || { echo "$(basename "$TF_VAR_rollouts_chart") is not in $LOCALBIN: run make cluster-tools." >&2; exit 1; }
  [ "$TF_VAR_nodes" -eq 1 ] || [ -f "$TF_VAR_strimzi_chart" ] \
    || { echo "$(basename "$TF_VAR_strimzi_chart") is not in $LOCALBIN: run make cluster-tools." >&2; exit 1; }
}
