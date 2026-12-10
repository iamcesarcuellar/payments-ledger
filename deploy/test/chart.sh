#!/bin/sh
# The chart's checks (make lint's chart check, docs/testing.md, ADR 193), without a cluster, each a pinned tool in a
# container. Each runs even when one before it failed, and the end says which failed.
#   - lint: the chart's shape (helm lint --strict, a warning is an error) with the values of each case;
#   - schema: the values of each case against values.schema.json, which every drawing applies, and the drawing of each
#     case into the build folder: the values by default with only what the chart requires (tests/values/required.yaml),
#     everything on (tests/values/everything.yaml), the example of a local cluster (values-local.yaml, with
#     environment=local), and everything on in the blue-green form of the changes of version (tests/values/blue-green.yaml
#     over everything.yaml, ADR 225);
#   - kubernetes: every manifest drawn, against the schemas of Kubernetes 1.37.0, the version the local cluster runs
#     (ADR 195), strict (kubeconform: a field the schema does not know is an error), read from one commit of their
#     published repository. Argo Rollouts' kinds (Rollout, AnalysisTemplate) have no schema there: the chart's own tests
#     check them, and make test-versions has the cluster's API server check them against their definitions, strictly;
#   - templates: the chart's own tests of its templates (helm-unittest, tests/*_test.yaml): with the values by default,
#     with everything on, and with invalid values, which it must refuse, naming them;
#   - security: a review of good practices over every manifest drawn (Trivy's checks of Kubernetes), every finding fixed
#     or excepted in .trivyignore.yaml with its reason and its review date (ADR 182).
# chart.sh [<chart folder>] checks a copy of the chart instead, under target/, as its bites do (docs/testing.md).
set -u
cd "$(dirname "$0")/../.."

LEDGER_TEST_USER=${LEDGER_TEST_USER:-$(id -u):$(id -g)}
export LEDGER_TEST_USER
chart=${1:-deploy/chart}
kubernetes=1.37.0
schemas=https://raw.githubusercontent.com/yannh/kubernetes-json-schema/e62c03bd5a52fd34ff6ac28d083e2a300e0ae7c1
cases="required everything local blue-green"
failed=""
work=target/chart/work
drawn=target/chart/drawn
# The scanner's container also mounts the folder where make audit saves the images: made here as the host's user, or
# Docker would make it as root, and the next make audit or make sbom could not write into it.
mkdir -p target/chart/schemas "$work" "$drawn" backend/tests/target/audit

helm() {
  docker compose --profile checks run --rm -T check-helm "$@"
}

# The values of a case, as arguments of helm.
values() {
  case "$1" in
    local) echo "--values /repository/$chart/values-local.yaml --set environment=local" ;;
    blue-green) echo "--values /repository/$chart/tests/values/everything.yaml --values /repository/$chart/tests/values/blue-green.yaml" ;;
    *) echo "--values /repository/$chart/tests/values/$1.yaml" ;;
  esac
}

step() {
  name=$1
  shift
  echo "== chart: $name"
  if "$@"; then
    echo "   chart $name: no finding"
  else
    failed="$failed $name"
  fi
}

lint() {
  result=0
  for case in $cases; do
    # shellcheck disable=SC2046 # the case's values are separate words on purpose
    helm lint --strict --quiet --kube-version "$kubernetes" "/repository/$chart" $(values "$case") || result=1
  done
  return $result
}

schema() {
  result=0
  rm -f "$drawn"/*.yaml
  for case in $cases; do
    # shellcheck disable=SC2046 # the case's values are separate words on purpose
    if ! helm template payments-ledger "/repository/$chart" --namespace payments-ledger --kube-version "$kubernetes" \
      $(values "$case") > "$drawn/$case.yaml"; then
      echo "   the case $case does not draw" >&2
      rm -f "$drawn/$case.yaml"
      result=1
    fi
  done
  return $result
}

kubernetes() {
  set -- "$drawn"/*.yaml
  [ -f "$1" ] || { echo "   nothing drawn to validate" >&2; return 1; }
  docker compose --profile checks run --rm -T check-kubeconform -strict -summary -output text \
    -kubernetes-version "$kubernetes" -cache /schemas -skip Rollout,AnalysisTemplate \
    -schema-location "$schemas/{{.NormalizedKubernetesVersion}}-standalone{{.StrictSuffix}}/{{.ResourceKind}}{{.KindSuffix}}.json" \
    "$@"
}

# The plugin writes beside the chart it tests: it tests a copy in the build folder.
templates() {
  rm -rf "${work:?}/chart"
  cp -R "$chart" "$work/chart"
  helm unittest --strict /work/chart
}

security() {
  set -- "$drawn"/*.yaml
  [ -f "$1" ] || { echo "   nothing drawn to review" >&2; return 1; }
  # Trivy runs as the host's user (ADR 177): its cache's volume, which Docker creates as root, is handed to that user.
  docker compose --profile checks run --rm --no-deps -T --user 0:0 --entrypoint chown check-trivy -R "$LEDGER_TEST_USER" \
    /cache || return 1
  docker compose --profile checks run --rm -T check-trivy config --skip-check-update --exit-code 1 --quiet \
    --ignorefile /repository/.trivyignore.yaml "/repository/$drawn"
}

step lint lint
step schema schema
step kubernetes kubernetes
step templates templates
step security security

if [ -n "$failed" ]; then
  echo "chart: findings in:$failed" >&2
  exit 1
fi
echo "chart: no finding"
