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

# The cluster, its kubeconfig's context, its node and the Docker network of its own.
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
export MACHINE_HOME DOCKER_CONFIG HOME KUBECONFIG KUBECACHEDIR TMPDIR XDG_CONFIG_HOME XDG_CACHE_HOME XDG_DATA_HOME \
  HELM_CONFIG_HOME HELM_CACHE_HOME HELM_DATA_HOME TF_DATA_DIR TF_PLUGIN_CACHE_DIR TF_CLI_CONFIG_FILE TF_IN_AUTOMATION \
  TF_INPUT CHECKPOINT_DISABLE TF_VAR_repository TF_VAR_cluster_dir TF_VAR_observability LOCALBIN CLUSTER_DIR
mkdir -p "$HOME" "$KUBECACHEDIR" "$TMPDIR" "$XDG_CONFIG_HOME" "$XDG_CACHE_HOME" "$XDG_DATA_HOME" "$HELM_CONFIG_HOME" \
  "$HELM_CACHE_HOME" "$HELM_DATA_HOME" "$TF_DATA_DIR" "$TF_PLUGIN_CACHE_DIR"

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

# The tools must be there (make cluster-tools); a missing one is named.
require_tools() {
  for tool in "$KIND" "$KUBECTL" "$TERRAFORM"; do
    [ -x "$tool" ] || { echo "$(basename "$tool") is not in $LOCALBIN: run make cluster-tools." >&2; exit 1; }
  done
}
