#!/bin/sh
# make audit (docs/testing.md, ADR 150): what the repository depends on and what it ships, each check a pinned tool in a
# container. Each check runs even when one before it failed, and the end says which failed.
#   - dependencies: the known vulnerabilities of the backend's and the panel's dependencies, of high or critical
#     severity and with a fixed version published (Trivy, over the poms and the panel's lockfile);
#   - licences: no dependency under a licence that would bind this project's own (Trivy's forbidden and restricted
#     categories), in the backend and in the panel's installed packages;
#   - secrets: none in the whole history of every branch, nor in the changes not committed yet (gitleaks, with the
#     allowances of .gitleaks.toml, each with its reason);
#   - images: the known vulnerabilities of the four images this project builds, of high or critical severity and with a
#     fixed version published (Trivy).
# Trivy's database of vulnerabilities is downloaded when it runs (public, no account) and kept in a volume of the
# project. Trivy never asks Maven's repositories (--offline-scan): it reads the poms of the dependencies from the
# project's own Maven repository, which compiling the backend fills first. AUDIT_ONLY=<check>,<check> runs some of them
# (dependencies, licences, secrets, images).
set -u
cd "$(dirname "$0")/../.."

LEDGER_TEST_USER=${LEDGER_TEST_USER:-$(id -u):$(id -g)}
export LEDGER_TEST_USER
failed=""
trivy="docker compose --profile checks run --rm check-trivy"
# The images are read from files that docker save writes here: the tools never get the Docker socket.
saved=backend/tests/target/audit
mkdir -p "$saved"

# Writes an image to a file of the build folder, for Trivy to read as /audit/<name>.tar.
save() {
  docker save --output "$saved/$1.tar" "$1"
}

check() {
  case ",${AUDIT_ONLY:-all}," in
    *",all,"* | *",$1,"*) ;;
    *) return 0 ;;
  esac
  name=$1
  shift
  echo "== $name"
  if "$@"; then
    echo "   $name: no finding"
  else
    failed="$failed $name"
  fi
}

# Every dependency of the backend, with its pom, in the project's Maven repository: what Trivy reads.
maven_repository() {
  docker compose --profile test run --rm --no-deps --user 0:0 --entrypoint chown tests "$LEDGER_TEST_USER" /maven \
    && docker compose --profile test run --rm --no-deps tests ./mvnw --batch-mode --no-transfer-progress --quiet \
      -P tests test-compile -Dledger.tests.database=none
}

dependencies() {
  maven_repository \
    && $trivy fs --scanners vuln --severity HIGH,CRITICAL --ignore-unfixed --offline-scan --exit-code 1 --quiet \
      --skip-dirs '**/target' --skip-dirs web/node_modules /repository
}

# The backend's dependencies and the panel's installed packages (the packages of its tools' image, not the image's own
# system, which ships nowhere), each scanned also when the other has findings. The licences accepted, each with its
# reason, are in .trivyignore.yaml.
licences() {
  status=0
  maven_repository \
    && $trivy fs --scanners license --severity HIGH,CRITICAL --offline-scan --exit-code 1 --quiet \
      --ignorefile /repository/.trivyignore.yaml --skip-dirs '**/target' /repository/backend \
    || status=1
  docker compose --profile checks build --quiet web-tools \
    && save payments-ledger-web-tools \
    && $trivy image --input /audit/payments-ledger-web-tools.tar --scanners license --pkg-types library \
      --severity HIGH,CRITICAL --offline-scan --exit-code 1 --quiet --ignorefile /repository/.trivyignore.yaml \
    || status=1
  return $status
}

secrets() {
  status=0
  docker compose --profile checks run --rm check-gitleaks git --redact --no-banner --log-opts=--all /repository \
    || status=1
  docker compose --profile checks run --rm check-gitleaks git --redact --no-banner --pre-commit /repository \
    || status=1
  return $status
}

# Every image is scanned, also after one with findings: the end says which had them.
images() {
  docker compose build --quiet api worker simulator web || return 1
  found=""
  for image in payments-ledger-api payments-ledger-worker payments-ledger-simulator payments-ledger-web; do
    if ! save "$image" \
      || ! $trivy image --input "/audit/$image.tar" --scanners vuln --severity HIGH,CRITICAL --ignore-unfixed \
        --offline-scan --exit-code 1 --quiet; then
      found="$found $image"
    fi
  done
  [ -z "$found" ] || { echo "   images with findings:$found"; return 1; }
}

check dependencies dependencies
check licences licences
check secrets secrets
check images images

if [ -n "$failed" ]; then
  echo "make audit: findings in:$failed" >&2
  exit 1
fi
echo "make audit: no finding"
