#!/bin/sh
# The cloud environment's checks (docs/operations/cloud.md, ADR 253), which need no account, use no credential and call
# no service of a cloud: the scripts of this folder, in a container with no network (check-cloud in compose.yaml).
#   cloud.sh test   make cloud-test: every test of the environment and the rules its plan keeps, with each size's values;
#                   and that nothing the repository runs names a credential, a profile or a secret of a cloud.
#   cloud.sh bites  make cloud-bites: takes away what protects the environment, one thing at a time, on a copy of its
#                   code, and checks that the test that guards each one fails.
#   cloud.sh lint   make lint's cloud check: what make cloud-test checks.
# Terraform and the providers are the ones LOCALBIN holds: what is missing is downloaded first, from their public
# registries.
set -u
cd "$(dirname "$0")/../.."
. deploy/cluster/env.sh

LEDGER_TEST_USER=${LEDGER_TEST_USER:-$(id -u):$(id -g)}
export LEDGER_TEST_USER
mkdir -p target/cloud

# What the environment's lock file names, in LOCALBIN.
providers() {
  sh deploy/cluster/tools.sh "$LOCALBIN" >/dev/null \
    && TF_DATA_DIR=$PWD/target/cloud/host "$TERRAFORM" -chdir=deploy/terraform/environments/aws init -input=false \
      -backend=false -lockfile=readonly >/dev/null
}

inside() {
  docker compose --profile checks run --rm -T check-cloud "deploy/cloud/$@"
}

tests() {
  git ls-files -z --cached --others --exclude-standard --deduplicate | inside test.mjs
}

providers || { echo "cloud: Terraform or its providers could not be downloaded." >&2; exit 1; }
case "${1:-}" in
  test | lint) tests ;;
  bites) inside bites.mjs </dev/null ;;
  *) echo "usage: cloud.sh test|bites|lint" >&2; exit 2 ;;
esac
