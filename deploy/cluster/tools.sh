#!/bin/sh
# make cluster-tools (ADR 196): kind, kubectl, Terraform and the charts of Argo Rollouts (ADR 226) and of Strimzi (ADR
# 263), downloaded as the Kubernetes projects do: each from the file its project publishes, at the version
# deploy/cluster/tools.env pins, checked against the SHA-256 written there, into a folder of programs (LOCALBIN, bin/ in
# the repository by default, which git ignores), under a name that carries its version. A program already there is left
# as it is: another project pointing at the same folder reuses it. A download whose checksum differs is removed and the
# command fails. Nothing is installed in the system, nothing is written outside that folder, and no other program is run
# but curl, sha256sum and unzip.
# Usage: sh deploy/cluster/tools.sh <folder>
set -eu
cd "$(dirname "$0")/../.."

folder=${1:?usage: tools.sh <folder of programs>}
. deploy/cluster/tools.env

if [ "$(uname -s)/$(uname -m)" != Linux/x86_64 ]; then
  echo "The cluster's tools are pinned for Linux on x86-64 only (deploy/cluster/tools.env); this is $(uname -s)/$(uname -m)." >&2
  exit 1
fi
mkdir -p "$folder"

# Downloads one file into the folder's temporary name and checks it against its checksum; removes it if it differs.
fetch() {
  url=$1
  part=$2
  sum=$3
  rm -f "$part"
  curl --fail --silent --show-error --location --proto '=https' --tlsv1.2 --output "$part" "$url"
  if [ "$(sha256sum "$part" | cut -d' ' -f1)" != "$sum" ]; then
    rm -f "$part"
    echo "The download of $url does not match its published checksum ($sum): removed." >&2
    exit 1
  fi
}

# A program published as a file of its own.
program() {
  target=$1
  url=$2
  sum=$3
  if [ -x "$target" ]; then
    echo "  $(basename "$target"): already in $folder"
    return 0
  fi
  fetch "$url" "$target.part" "$sum"
  chmod 0755 "$target.part"
  mv "$target.part" "$target"
  echo "  $(basename "$target"): downloaded from $url, checksum $sum"
}

program "$folder/kind-$KIND_VERSION" \
  "https://github.com/kubernetes-sigs/kind/releases/download/$KIND_VERSION/kind-linux-amd64" "$KIND_SHA256"
program "$folder/kubectl-$KUBECTL_VERSION" \
  "https://dl.k8s.io/release/$KUBECTL_VERSION/bin/linux/amd64/kubectl" "$KUBECTL_SHA256"

# Terraform is published as an archive: the archive is checked, and only its program is kept.
terraform="$folder/terraform-$TERRAFORM_VERSION"
if [ -x "$terraform" ]; then
  echo "  $(basename "$terraform"): already in $folder"
else
  archive="$folder/terraform-$TERRAFORM_VERSION.zip.part"
  url="https://releases.hashicorp.com/terraform/$TERRAFORM_VERSION/terraform_${TERRAFORM_VERSION}_linux_amd64.zip"
  fetch "$url" "$archive" "$TERRAFORM_SHA256"
  unzip -p "$archive" terraform > "$terraform.part"
  rm -f "$archive"
  chmod 0755 "$terraform.part"
  mv "$terraform.part" "$terraform"
  echo "  $(basename "$terraform"): downloaded from $url, checksum $TERRAFORM_SHA256"
fi

# A chart as its project publishes it: the archive itself, which Terraform installs (ADR 226, 263).
chart() {
  target=$1
  url=$2
  sum=$3
  if [ -f "$target" ]; then
    echo "  $(basename "$target"): already in $folder"
    return 0
  fi
  fetch "$url" "$target.part" "$sum"
  mv "$target.part" "$target"
  echo "  $(basename "$target"): downloaded from $url, checksum $sum"
}

chart "$folder/argo-rollouts-$ARGO_ROLLOUTS_CHART_VERSION.tgz" \
  "https://github.com/argoproj/argo-helm/releases/download/argo-rollouts-$ARGO_ROLLOUTS_CHART_VERSION/argo-rollouts-$ARGO_ROLLOUTS_CHART_VERSION.tgz" \
  "$ARGO_ROLLOUTS_CHART_SHA256"
strimzi=strimzi-kafka-operator-helm-3-chart-$STRIMZI_CHART_VERSION.tgz
chart "$folder/$strimzi" \
  "https://github.com/strimzi/strimzi-kafka-operator/releases/download/$STRIMZI_CHART_VERSION/$strimzi" \
  "$STRIMZI_CHART_SHA256"
echo "cluster tools: kind $KIND_VERSION, kubectl $KUBECTL_VERSION, Terraform $TERRAFORM_VERSION, Argo Rollouts' chart $ARGO_ROLLOUTS_CHART_VERSION and Strimzi's $STRIMZI_CHART_VERSION in $folder"
