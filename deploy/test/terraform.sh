#!/bin/sh
# The local environment's Terraform, checked without a cluster (make lint's terraform check, docs/testing.md, ADR 197).
# Each step runs even when one before it failed, and the end says which failed.
#   - format: every file of deploy/terraform as terraform fmt writes it;
#   - validate: the local environment and its modules, with the providers its lock file names and no other (terraform
#     init -lockfile=readonly, without the state);
#   - security: Trivy's review of the Terraform's settings, as the chart's manifests are reviewed (ADR 182);
#   - opentofu: OpenTofu validates a copy in the build folder, with the providers its own registry publishes: the
#     repository's lock file is neither read nor written (ADR 197).
# Terraform is the one make cluster-tools downloads and checks (it is downloaded here when it is missing).
set -u
cd "$(dirname "$0")/../.."
. deploy/cluster/env.sh

LEDGER_TEST_USER=${LEDGER_TEST_USER:-$(id -u):$(id -g)}
export LEDGER_TEST_USER
failed=""
checks=$PWD/target/terraform

step() {
  name=$1
  shift
  started=$(date +%s)
  if "$@"; then
    echo "   $name: no finding ($(( $(date +%s) - started )) s)"
  else
    echo "   $name: findings ($(( $(date +%s) - started )) s)" >&2
    failed="$failed $name"
  fi
}

format() {
  "$TERRAFORM" fmt -check -recursive -diff deploy/terraform
}

# Its own working data, apart from the environment's state.
validate() {
  TF_DATA_DIR=$checks/validate "$TERRAFORM" -chdir="$environment" init -input=false -backend=false \
    -lockfile=readonly >/dev/null && TF_DATA_DIR=$checks/validate "$TERRAFORM" -chdir="$environment" validate -no-color
}

security() {
  docker compose --profile checks run --rm -T check-trivy config --skip-check-update --exit-code 1 --quiet \
    --ignorefile /repository/.trivyignore.yaml /repository/deploy/terraform
}

opentofu() {
  rm -rf "${checks:?}/opentofu/copy" "$checks/opentofu/data"
  mkdir -p "$checks/opentofu/providers"
  cp -R deploy/terraform "$checks/opentofu/copy"
  rm -f "$checks/opentofu/copy/environments/local/.terraform.lock.hcl"
  docker compose --profile checks build --quiet check-opentofu \
    && docker compose --profile checks run --rm -T check-opentofu init -input=false -backend=false -no-color >/dev/null \
    && docker compose --profile checks run --rm -T check-opentofu validate -no-color
}

sh deploy/cluster/tools.sh "$LOCALBIN" >/dev/null || { echo "   the cluster's tools could not be downloaded" >&2; exit 1; }
step format format
step validate validate
step security security
step opentofu opentofu

if [ -n "$failed" ]; then
  echo "terraform: findings in:$failed" >&2
  exit 1
fi
echo "terraform: no finding"
