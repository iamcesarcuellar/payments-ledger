#!/bin/sh
# make audit (docs/testing.md, ADR 150): what the repository depends on and what it ships, each check a pinned tool in a
# container. Each check runs even when one before it failed, and the end says which failed.
#   - exceptions: every exception of .trivyignore.yaml says why (its statement) and until when (its expired_at, its
#     review date), and so does every alert the passive scan accepts (deploy/test/scan.yaml, its "# why:" and
#     "# review:" lines) and every update Dependabot holds back (.github/dependabot.yml, its comment and the date it is
#     "reviewed by"), and so does every package a Dockerfile pins because its base lacks a fix (its "# fix:" line,
#     ADR 187); none is past its date (ADR 182);
#   - dependencies: the known vulnerabilities of the backend's and the panel's dependencies, of high or critical
#     severity, with a fixed version published or not (Trivy, over the poms and the panel's lockfile);
#   - licences: no dependency under a license that would bind this project's own (Trivy's forbidden and restricted
#     categories), in the backend and in the panel's installed packages;
#   - secrets: none in the whole history of every branch, nor in the changes not committed yet (gitleaks, with the
#     allowances of .gitleaks.toml, each with its reason);
#   - images: the known vulnerabilities of the four images this project builds, of high or critical severity, with a
#     fixed version published or not (Trivy);
#   - inventory: make sbom writes the inventory of components of each image and of the repository (CycloneDX, into
#     target/sbom), and every package found in an image has its line in NOTICE, every line names a package an image
#     carries, and every license there that asks more than keeping a notice is accepted (ADR 189).
# A finding is fixed, or excepted in .trivyignore.yaml with its reason and its review date (ADR 182).
# Trivy's database of vulnerabilities is downloaded when it runs (public, no account) and kept in a volume of the
# project. Trivy never asks Maven's repositories (--offline-scan): it reads the poms of the dependencies from the
# project's own Maven repository, which compiling the backend fills first. AUDIT_ONLY=<check>,<check> runs some of them
# (exceptions, dependencies, licences, secrets, images, inventory).
set -u
cd "$(dirname "$0")/../.."

LEDGER_TEST_USER=${LEDGER_TEST_USER:-$(id -u):$(id -g)}
export LEDGER_TEST_USER
failed=""
trivy="docker compose --profile checks run --rm check-trivy"
# The images are read from files that docker save writes here: the tools never get the Docker socket. They are large
# (about 1.3 GB for the images of one run) and only this run reads them: they are removed when it ends, also when a
# check failed or the run was stopped. The folder stays, the host user's, for the scanner's container to mount: it is
# made before the scanner's first run, or Docker would make it, as root, for the mount.
saved=backend/tests/target/audit
mkdir -p "$saved"
trap 'rm -f "$saved"/*.tar' EXIT
trap 'exit 130' INT
# Trivy runs as the host's user, as every container of the tests and the checks (ADR 177): its cache's volume, which
# Docker creates as root, is handed to that user before Trivy writes in it.
docker compose --profile checks run --rm --no-deps --user 0:0 --entrypoint chown check-trivy -R "$LEDGER_TEST_USER" /cache \
  || exit 1
trap 'exit 143' TERM

# Writes an image to a file of the build folder, for Trivy to read as /audit/<name>.tar: the tag compose builds, alone,
# never the other tags of the same name (a rehearsal's versions, make test-versions).
save() {
  docker save --output "$saved/$1.tar" "$1:latest"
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

# Each exception names its kind's identifier, says why and gives its review date, which is not past (ADR 182).
exceptions() {
  status=0
  awk -v today="$(date -u +%Y-%m-%d)" '
    function close_entry() {
      if (id == "") return
      if (!statement) { print "   " kind " " id ": no statement of why"; bad = 1 }
      if (review == "") { print "   " kind " " id ": no review date (expired_at)"; bad = 1 }
      else if (review < today) { print "   " kind " " id ": its review date " review " has passed"; bad = 1 }
      id = ""
    }
    /^[a-z]+:/ { close_entry(); kind = $1; next }
    /^  - id:/ { close_entry(); id = $3; statement = 0; review = ""; next }
    /^    statement:/ { statement = 1 }
    /^    expired_at:/ { review = $2 }
    END { close_entry(); exit bad }' .trivyignore.yaml || status=1
  awk -v today="$(date -u +%Y-%m-%d)" '
    /^ *# why: / { why = 1; next }
    /^ *# review: / { review = $3; next }
    /^ *- ruleId:/ {
      if (!why) { print "   the scan accepts rule " $3 " with no reason (# why:)"; bad = 1 }
      if (review == "") { print "   the scan accepts rule " $3 " with no review date (# review:)"; bad = 1 }
      else if (review < today) { print "   the scan accepts rule " $3 " past its review date " review; bad = 1 }
      why = 0; review = ""
    }
    END { exit bad }' deploy/test/scan.yaml || status=1
  awk -v today="$(date -u +%Y-%m-%d)" '
    /^ *ignore:/ { held = 1; why = 0; review = ""; next }
    /^  - package-ecosystem:/ { held = 0; next }
    held && /^ *# / {
      why = 1
      if (match($0, /reviewed by [0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]/)) review = substr($0, RSTART + 12, 10)
      next
    }
    held && /^ *- dependency-name:/ {
      if (!why) { print "   Dependabot holds back " $3 " with no reason"; bad = 1 }
      if (review == "") { print "   Dependabot holds back " $3 " with no review date (reviewed by)"; bad = 1 }
      else if (review < today) { print "   Dependabot holds back " $3 " past its review date " review; bad = 1 }
      why = 0; review = ""
    }
    END { exit bad }' .github/dependabot.yml || status=1
  # The images take their system's patches from a newer base, never from an upgrade at each build (ADR 187). A package
  # the base does not bring up to its fix yet is pinned in the Dockerfile, right under a "# fix:" line that names what
  # it closes and its review date, at most three months ahead like any exception of a vulnerability.
  awk -v today="$(date -u +%Y-%m-%d)" -v limit="$(date -u -d '+3 months' +%Y-%m-%d)" '
    FNR == 1 { fix = 0 }
    /^# fix: / {
      fix = FNR
      if ($0 !~ /closes CVE-[0-9]/) { print "   " FILENAME ":" FNR ": a pinned fix that names no vulnerability it closes"; bad = 1 }
      review = ""
      if (match($0, /review by [0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]/)) review = substr($0, RSTART + 10, 10)
      if (review == "") { print "   " FILENAME ":" FNR ": a pinned fix with no review date (review by)"; bad = 1 }
      else if (review < today) { print "   " FILENAME ":" FNR ": a pinned fix past its review date " review; bad = 1 }
      else if (review > limit) { print "   " FILENAME ":" FNR ": a pinned fix reviewed by " review ", more than three months ahead"; bad = 1 }
      next
    }
    /apk (add|upgrade)/ {
      if ($0 ~ /apk upgrade/) { print "   " FILENAME ":" FNR ": the base'"'"'s packages upgraded at each build"; bad = 1 }
      else if (fix != FNR - 1) { print "   " FILENAME ":" FNR ": a package added with no \"# fix:\" line right above it"; bad = 1 }
    }
    END { exit bad }' backend/Dockerfile web/Dockerfile || status=1
  return $status
}

dependencies() {
  maven_repository \
    && $trivy fs --scanners vuln --severity HIGH,CRITICAL --offline-scan --exit-code 1 --quiet \
      --ignorefile /repository/.trivyignore.yaml --skip-dirs '**/target' --skip-dirs web/node_modules /repository
}

# The backend's dependencies and the panel's installed packages (the packages of its tools' image, not the image's own
# system, which ships nowhere), each scanned also when the other has findings. The licenses accepted, each with its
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
      || ! $trivy image --input "/audit/$image.tar" --scanners vuln --severity HIGH,CRITICAL --offline-scan \
        --exit-code 1 --quiet --ignorefile /repository/.trivyignore.yaml; then
      found="$found $image"
    fi
  done
  [ -z "$found" ] || { echo "   images with findings:$found"; return 1; }
}

# The inventories of components, written as make sbom writes them, against NOTICE and the licenses accepted.
inventory() {
  sh deploy/test/sbom.sh && sh deploy/test/inventory.sh
}

check exceptions exceptions
check dependencies dependencies
check licences licences
check secrets secrets
check images images
check inventory inventory

if [ -n "$failed" ]; then
  echo "make audit: findings in:$failed" >&2
  exit 1
fi
echo "make audit: no finding"
