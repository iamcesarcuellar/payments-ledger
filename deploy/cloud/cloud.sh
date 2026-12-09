#!/bin/sh
# The cloud environment's checks and its cost (docs/operations/cloud.md, ADR 253, 254), which need no account, use no
# credential and call no service of a cloud: the scripts of this folder, in a container with no network (check-cloud in
# compose.yaml).
#   cloud.sh test    make cloud-test: every test of the environment and the rules its plan keeps, with each size's
#                    values; and that nothing the repository runs names a credential, a profile or a secret of a cloud.
#   cloud.sh bites   make cloud-bites: takes away what protects the environment, one thing at a time, on a copy of its
#                    code, and checks that the test that guards each one fails.
#   cloud.sh cost    make cloud-cost: what each size would cost, into docs/operations/cloud-cost.md and its Spanish.
#   cloud.sh prices  make cloud-prices: the prices it costs, from the public lists of AWS (deploy/cloud/prices.sh, which
#                    downloads them before the container).
#   cloud.sh lint    make lint's cloud check: what make cloud-test checks, and that the document says what it would cost.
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

# As inside, for a script that writes in a folder of the repository, which the container only reads.
writing() {
  folder=$1
  shift
  docker compose --profile checks run --rm -T --volume "$PWD/$folder:/repository/$folder" check-cloud "deploy/cloud/$@" </dev/null
}

tests() {
  git ls-files -z --cached --others --exclude-standard --deduplicate | inside test.mjs
}

# The CI shows a warning on the run's page when it is told that it is the CI.
costs() {
  docker compose --profile checks run --rm -T --env GITHUB_ACTIONS check-cloud deploy/cloud/cost.mjs --check </dev/null
}

case "${1:-}" in
  test | bites | cost | prices | lint) ;;
  *) echo "usage: cloud.sh test|bites|cost|prices|lint" >&2; exit 2 ;;
esac
providers || { echo "cloud: Terraform or its providers could not be downloaded." >&2; exit 1; }
case "$1" in
  test) tests ;;
  bites) inside bites.mjs </dev/null ;;
  cost) writing docs cost.mjs ;;
  prices) sh deploy/cloud/prices.sh && writing deploy/cloud prices.mjs ;;
  lint)
    failed=0
    tests || failed=1
    costs || failed=1
    exit $failed
    ;;
esac
