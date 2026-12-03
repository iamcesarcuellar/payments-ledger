#!/bin/sh
# make cluster-down (docs/operations/cluster.md, ADR 195, 197): the local environment destroyed by Terraform, the
# cluster last, its data with it; then whatever a failed run left (a cluster Terraform did not record), and the check
# that nothing of the cluster is left: no container, network, volume or kubeconfig context. Harmless when it is down.
set -eu
cd "$(dirname "$0")/../.."
. deploy/cluster/env.sh
started=$(date +%s)

if [ -x "$TERRAFORM" ] && [ -s "$TF_STATE" ]; then
  # The images' tag does not matter to a destroy; a valid one is given when the images are gone.
  TF_VAR_images_tag=$(sh deploy/cluster/cluster.sh tag 2>/dev/null) || TF_VAR_images_tag=local-000000000000
  export TF_VAR_images_tag
  terraform_init
  if [ -n "$(terraform state list 2>/dev/null)" ]; then
    if ! cluster_exists; then
      echo "  the state describes a cluster that is gone: nothing to destroy inside it"
    elif ! terraform destroy -input=false -auto-approve -compact-warnings -no-color; then
      echo "  terraform destroy failed: the cluster is deleted with everything inside it" >&2
    fi
  fi
fi
sh deploy/cluster/cluster.sh delete
rm -f "$TF_STATE" "$TF_STATE.backup" "$CLUSTER_DIR/authority.crt"
sh deploy/cluster/cluster.sh gone
echo "  down in $(( $(date +%s) - started )) s"
