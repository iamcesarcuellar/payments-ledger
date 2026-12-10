#!/bin/sh
# make test-iso20022 (docs/testing.md, ADR 145): the simulated rail's messages and the bank's and settlement's files
# against the official ISO 20022 schemas of their exact versions. The schemas are not copied into the repository or an
# image: they are taken from ISO20022_SCHEMAS, a folder outside the repository where a person put the official files.
# Without it, this asks the official archive for them, into the tests' build folder; the archive today refuses automated
# downloads, so it ends by saying what to do (ADR 153). It runs by hand, and in a workflow of its own that main does not
# require.
set -eu
cd "$(dirname "$0")/../.."

ARCHIVE='https://www.iso20022.org/catalogue-messages/iso-20022-messages-archive'
MESSAGES='pacs.008.001.08 pacs.002.001.10 pacs.004.001.09 pacs.028.001.03 pain.001.001.09 pain.002.001.10 camt.054.001.08 camt.053.001.08'
target=backend/tests/target/iso20022
export LEDGER_TEST_USER="$(id -u):$(id -g)"

fail() {
  printf 'make test-iso20022: %s\n' "$*" >&2
  exit 1
}

mkdir -p "$target/schemas"
if [ -n "${ISO20022_SCHEMAS:-}" ]; then
  [ -d "$ISO20022_SCHEMAS" ] || fail "ISO20022_SCHEMAS is not a folder: $ISO20022_SCHEMAS"
  schemas=$(cd "$ISO20022_SCHEMAS" && pwd)
  case "$schemas/" in
    "$(pwd)/"*) fail "ISO20022_SCHEMAS is inside the repository; the official schemas stay out of it (ADR 145)" ;;
  esac
  echo "ISO 20022: the official schemas are taken from $schemas"
else
  # The official archive, read when the check runs. Its answer decides what follows.
  status=$(docker compose --progress quiet --profile checks run --rm --no-deps check-iso20022-download --silent \
    --show-error --location --max-time 60 --user-agent 'payments-ledger-schema-check' --output archive.html \
    --write-out '%{http_code}' "$ARCHIVE?business-domain=1" 2>"$target/download.log") || true
  [ -s "$target/download.log" ] && status="$status ($(tr '\n' ' ' < "$target/download.log"))"
  case "$status" in
    200)
      fail "the official archive answered, but this check does not know yet the address of each schema in it, and" \
        "validated nothing. Download the schemas of $MESSAGES from $ARCHIVE and run" \
        "make test-iso20022 ISO20022_SCHEMAS=<folder>; then record their addresses here (ADR 145)."
      ;;
    *)
      fail "the official archive ($ARCHIVE) refused the download, answering: $status." \
        "The official schemas could not be obtained, and nothing was validated. To validate, download the schemas of" \
        "$MESSAGES from that archive in a browser, into a folder outside the repository, and run" \
        "make test-iso20022 ISO20022_SCHEMAS=<folder> (ADR 145)."
      ;;
  esac
fi

# The Maven repository's folder belongs to the host's user, also when its volume or its folder was just created as root.
docker compose --profile test run --rm --no-deps --user 0:0 --entrypoint chown tests "$LEDGER_TEST_USER" /maven
docker compose --profile test run --rm --no-deps --volume "$schemas:/iso20022:ro" tests \
  ./mvnw --batch-mode --no-transfer-progress --quiet -P tests -pl tests -am test \
  -Dsurefire.failIfNoSpecifiedTests=false -Dledger.tests.database=none -Dledger.tests.excluded= -Dgroups=iso20022 \
  -Dledger.tests.iso20022.schemas=/iso20022 -Dledger.tests.summary=/workspace/tests/target/iso20022/run-summary.txt
cat "$target/summary.txt"
