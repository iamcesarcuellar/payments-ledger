#!/bin/sh
# make lint (docs/testing.md, ADR 148): every static check of the repository, each a pinned tool in a container, every
# warning an error. Each check runs even when one before it failed, and the end says which failed.
#   - Java: the compiler with every warning (-Xlint:all) and Error Prone, warnings as errors; and the format (Spotless,
#     palantir-java-format) of every source;
#   - the panel: its types (strict), its linter (ESLint, no warning allowed) and its format (Prettier);
#   - the Dockerfiles (hadolint, and their bases pinned by digest as compose.yaml names them), the compose file (docker
#     compose config), the CI's workflows (actionlint), the links of
#     every document (lychee, the repository's own links and anchors, without the network) and the OpenAPI document and
#     its Spanish (Spectral, its rules for OpenAPI);
#   - the figures of the documents of the measures and of the front page, and the charts, against the data kept of the runs
#     (deploy/load/document.mjs, ADR 258); the documents' diagrams, against the code (deploy/docs/diagrams.mjs, ADR 273);
#     the social preview, against the picture its command draws (deploy/docs/social-preview.mjs, ADR 304); what the front
#     page names, and the documents' pictures (deploy/docs/front-page.mjs, ADR 272); the captures of the panel
#     (deploy/captures/check.mjs, ADR 277); the documents' lists that come from the code, against it
#     (deploy/docs/reference.mjs, ADR 278); the register of the decision records (deploy/docs/decisions.mjs, ADR 279); and
#     the two languages, each document with its Spanish pair saying the same, and the texts of the panel and of the
#     captures with the same keys in each language (deploy/docs/parity.mjs, ADR 282); and the API reference, its pages and
#     its Spanish document what the OpenAPI document and its recorded examples give, every operation, parameter and field
#     with its text, every example matching its schema and every English text with its Spanish
#     (deploy/docs/api-reference.mjs, ADR 287, 288, 289); and the English of every file in American spelling, with one
#     name for each thing (deploy/docs/spelling.mjs, ADR 300); and the product's version, the same in every place that
#     carries it (deploy/docs/version.mjs, ADR 301);
#   - the chart (deploy/test/chart.sh, ADR 193): its shape, its values against its schema, every manifest it draws
#     against the schemas of the Kubernetes version it is validated for, its own tests of its templates, and a review of
#     good practices of security, without a cluster;
#   - the Terraform of the local environment and of the cloud's (deploy/test/terraform.sh, ADR 197): its format, its
#     validation with the providers its lock files name, Trivy's review of its settings and OpenTofu's validation of a
#     copy, without a cluster and without an account;
#   - the cloud's environment (deploy/cloud/cloud.sh, ADR 253, 254): its tests with a simulated provider and the rules its
#     plan keeps, that nothing the repository runs names a credential of a cloud, and that the document of its cost says
#     what its code and the prices come to, with no network.
# LINT_ONLY=<check>,<check> runs some of them (java, format, panel, dockerfiles, compose, workflows, links, openapi,
# figures, diagrams, social-preview, front-page, captures, reference, api-reference, decisions, parity, spelling, version,
# chart, terraform, cloud).
set -u
cd "$(dirname "$0")/../.."

LEDGER_TEST_USER=${LEDGER_TEST_USER:-$(id -u):$(id -g)}
export LEDGER_TEST_USER
failed=""

check() {
  case ",${LINT_ONLY:-all}," in
    *",all,"* | *",$1,"*) ;;
    *) return 0 ;;
  esac
  name=$1
  shift
  echo "== $name"
  started=$(date +%s.%N)
  if "$@"; then
    echo "   $name: no finding ($(awk -v from="$started" -v to="$(date +%s.%N)" 'BEGIN { printf "%.1f", to - from }') s)"
  else
    failed="$failed $name"
  fi
}

# The Maven repository's folder belongs to the host's user, also when its volume or its folder was just created as root.
maven_folder() {
  docker compose --profile test run --rm --no-deps --user 0:0 --entrypoint chown tests "$LEDGER_TEST_USER" /maven
}

# Compiled again from nothing, so that every warning shows; only the compiled classes go, not the reports of earlier runs
# that the modules' target folders keep (a rehearsal's, the stack's summaries), as a clean would.
java() {
  maven_folder && docker compose --profile test run --rm --no-deps tests sh -c \
    "find . -type d \( -path '*/target/classes' -o -path '*/target/test-classes' \) -prune -exec rm -rf {} + \
      && ./mvnw --batch-mode --no-transfer-progress --quiet -P analysis,tests,benchmarks test-compile \
        -Dledger.tests.database=none"
}

java_format() {
  maven_folder && docker compose --profile test run --rm --no-deps tests ./mvnw --batch-mode --no-transfer-progress \
    --quiet -P tests,benchmarks spotless:check
}

panel() {
  docker compose --profile checks build --quiet web-tools \
    && docker compose --profile checks run --rm web-tools sh -c \
      'tsc --pretty false -p tsconfig.app.json && tsc --pretty false -p tsconfig.node.json \
        && tsc --pretty false -p tsconfig.tests.json && eslint --max-warnings 0 . && prettier --check --log-level warn .'
}

# The Dockerfiles (hadolint), and the bases of the images this project builds (ADR 187): every FROM of a registry's image
# pinned by its digest, and named as it is in compose.yaml's x-base-images, which the containers and the CI's cache use.
dockerfiles() {
  docker compose --profile checks run --rm check-hadolint hadolint --failure-threshold style \
    backend/Dockerfile web/Dockerfile web/Dockerfile.tools deploy/chart-tools/Dockerfile deploy/opentofu/Dockerfile \
    deploy/test/versions/Dockerfile deploy/captures/ffmpeg.Dockerfile \
    || return 1
  pinned=$(awk '/^x-base-images:/ { inside = 1; next }
    inside && /^[^ #]/ { exit }
    inside && $2 ~ /^&[a-z-]+-image$/ { print $3 }' compose.yaml)
  result=0
  for base in $(awk 'toupper($1) == "FROM" && $2 ~ /[:@]/ { print $2 }' backend/Dockerfile web/Dockerfile); do
    case "$base" in
      *@sha256:*) ;;
      *) echo "   $base: a base not pinned by its digest" >&2; result=1; continue ;;
    esac
    if ! printf '%s\n' "$pinned" | grep -qxF "$base"; then
      echo "   $base: not in compose.yaml's x-base-images as the Dockerfile names it" >&2
      result=1
    fi
  done
  return $result
}

compose() {
  docker compose --profile '*' config --quiet
}

workflows() {
  docker compose --profile checks run --rm check-actionlint -color=false
}

# Each directive that silences ShellCheck says why, on its own line (ADR 148).
suppressions() {
  found=$(git grep --untracked -nE 'shellcheck disable=[A-Z0-9,]+[[:space:]]*$' -- '*.sh') || true
  [ -z "$found" ] || { printf '   without its reason: %s\n' "$found" >&2; return 1; }
}

# The build folders (target, which git ignores) hold copies of third parties' documents, such as the providers' that
# OpenTofu downloads for the terraform check: they are not the repository's.
links() {
  docker compose --profile checks run --rm check-lychee --offline --include-fragments --no-progress \
    --exclude-path '(^|/)target/' --exclude-path web/node_modules './**/*.md'
}

openapi() {
  docker compose --profile checks run --rm check-spectral lint --fail-severity hint --ruleset .spectral.yaml \
    docs/api/openapi.json docs/es/api/openapi.json
}

figures() {
  docker compose --profile checks run --rm check-figures
}

captures() {
  docker compose --profile checks run --rm -T check-documents node deploy/captures/check.mjs
}

decisions() {
  docker compose --profile checks run --rm -T check-documents node deploy/docs/decisions.mjs --check
}

# The chart's tools are built from the project's Dockerfile, then the chart is checked.
chart() {
  docker compose --profile checks build --quiet check-helm && sh deploy/test/chart.sh
}

check java java
check format java_format
check panel panel
check dockerfiles dockerfiles
check compose compose
check workflows workflows
check suppressions suppressions
check links links
check openapi openapi
check figures figures
check diagrams sh deploy/docs/diagrams.sh --check
check social-preview sh deploy/docs/social-preview.sh --check
check front-page sh deploy/docs/front-page.sh
check captures captures
check reference sh deploy/docs/reference.sh --check
check api-reference sh deploy/docs/api-reference.sh --check
check decisions decisions
check parity sh deploy/docs/parity.sh
check spelling sh deploy/docs/spelling.sh --check
check version sh deploy/docs/version.sh --check
check chart chart
check terraform sh deploy/test/terraform.sh
check cloud sh deploy/cloud/cloud.sh lint

if [ -n "$failed" ]; then
  echo "make lint: findings in:$failed" >&2
  exit 1
fi
echo "make lint: no finding"
