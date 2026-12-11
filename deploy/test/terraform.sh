#!/bin/sh
# The Terraform of both environments, the local cluster's and the cloud's, checked without a cluster and without an account
# (make lint's terraform check, docs/testing.md, ADR 197, 253). Each step runs even when one before it failed, and the end
# says which failed.
#   - format: every file of deploy/terraform as terraform fmt writes it;
#   - validate: each environment and its modules, with the providers its lock file names and no other (terraform init
#     -lockfile=readonly, without the state);
#   - security: Trivy's review of the settings, as the chart's manifests are reviewed (ADR 182): with the values of the
#     cloud's production size, every finding; with the small one's, the high and the critical ones, since it leaves out on
#     purpose what keeps the production size from being deleted (ADR 251);
#   - opentofu: OpenTofu validates a copy in the build folder, with the providers its own registry publishes, but for the
#     one of AWS, which is the one Terraform downloaded (deploy/opentofu/opentofu.rc): the repository's lock files are
#     neither read nor written (ADR 197).
# Terraform is the one make cluster-tools downloads and checks (it is downloaded here when it is missing).
set -u
cd "$(dirname "$0")/../.."
. deploy/cluster/env.sh

LEDGER_TEST_USER=${LEDGER_TEST_USER:-$(id -u):$(id -g)}
export LEDGER_TEST_USER
failed=""
checks=$PWD/target/terraform
environments="local aws"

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

# Each environment with its own working data, apart from its state. The cloud's tests are checked by running them (make
# cloud-test): terraform validate takes a module that a test asks about for an environment of its own, and refuses the
# secrets', whose values pass from one module to another and are written nowhere.
validate() {
  result=0
  for environment in $environments; do
    folder=deploy/terraform/environments/$environment
    TF_DATA_DIR=$checks/validate/$environment "$TERRAFORM" -chdir="$folder" init -input=false -backend=false \
      -lockfile=readonly >/dev/null \
      && TF_DATA_DIR=$checks/validate/$environment "$TERRAFORM" -chdir="$folder" validate -no-tests -no-color >/dev/null \
      || { echo "   the $environment environment is not valid" >&2; result=1; }
  done
  return $result
}

review() {
  size=$1
  shift
  docker compose --profile checks run --rm -T check-trivy config --skip-check-update --exit-code 1 --quiet \
    --table-mode detailed --ignorefile /repository/.trivyignore.yaml \
    --tf-vars "/repository/deploy/terraform/environments/aws/examples/$size.tfvars" "$@" /repository/deploy/terraform
}

security() {
  result=0
  # The scanner's container mounts the audit's folder: made here, the host user's, before Docker makes it as root.
  mkdir -p backend/tests/target/audit
  # Trivy runs as the host's user (ADR 177): its cache's volume, which Docker creates as root, is handed to that user.
  docker compose --profile checks run --rm --no-deps -T --user 0:0 --entrypoint chown check-trivy -R "$LEDGER_TEST_USER" \
    /cache || return 1
  review production || result=1
  review small --severity HIGH,CRITICAL || result=1
  return $result
}

tofu() {
  docker compose --profile checks run --rm -T --env "TF_DATA_DIR=/work/data/$environment" \
    --workdir "/work/copy/environments/$environment" check-opentofu "$@"
}

# Its own data each time, so that it installs each provider from where its settings say; what its registry gave stays. The
# tests stay out of the copy: they are written in Terraform's own way of simulating a provider.
opentofu() {
  [ -d "$LOCALBIN/terraform-providers/registry.terraform.io/hashicorp/aws" ] \
    || { echo "   the provider of AWS is not in $LOCALBIN: validating the cloud's environment downloads it" >&2; return 1; }
  rm -rf "${checks:?}/opentofu/copy" "$checks/opentofu/data"
  mkdir -p "$checks/opentofu/providers" "$checks/opentofu/data"
  cp -R deploy/terraform "$checks/opentofu/copy"
  rm -rf "$checks"/opentofu/copy/environments/*/.terraform.lock.hcl "$checks"/opentofu/copy/environments/*/tests
  docker compose --profile checks build --quiet check-opentofu || return 1
  result=0
  for environment in $environments; do
    tofu init -input=false -backend=false -no-color >/dev/null && tofu validate -no-color >/dev/null \
      || { echo "   the $environment environment is not valid" >&2; result=1; }
  done
  return $result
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
