#!/bin/sh
# make sbom (ADR 189): the inventory of components of each image this project builds, and of the repository, in
# CycloneDX (JSON), as Trivy finds them, written into target/sbom, which git ignores and the CI keeps with its runs.
#   - The four images, built by the command the stacks use (docker compose build), saved to files and read by Trivy
#     offline: the tools never get the Docker socket.
#   - Trivy does not see the Java runtime that jlink copies into the Java images, since no package database names it:
#     this adds it to their inventories, read from the runtime's own release file, where the build writes who builds
#     the JDK it was linked from and its full version. The component says that it was added this way.
#   - The repository: the backend's dependencies as its poms declare them, read from the project's Maven repository,
#     which compiling the backend fills first, and the panel's, from its lockfile, those of its build and tests included.
# An inventory says what a tool found: it is not a certification, nor a promise that nothing in it is vulnerable.
set -eu
cd "$(dirname "$0")/../.."

LEDGER_TEST_USER=${LEDGER_TEST_USER:-$(id -u):$(id -g)}
export LEDGER_TEST_USER
out=target/sbom
saved=backend/tests/target/audit
# The inventory leaves through the container's output (-T keeps its logs apart): the repository is read-only inside.
trivy="docker compose --profile checks run --rm -T check-trivy"
# The scanner's container mounts the images' folder: made here, the host user's, before Docker makes it as root.
mkdir -p "$out" "$saved"
# Trivy runs as the host's user (ADR 177): its cache's volume, which Docker creates as root, is handed to that user first.
docker compose --profile checks run --rm --no-deps -T --user 0:0 --entrypoint chown check-trivy -R "$LEDGER_TEST_USER" /cache \
  || exit 1
images="payments-ledger-api payments-ledger-worker payments-ledger-simulator payments-ledger-web"

# The Java runtime of an image as a CycloneDX component, from its release file; nothing for an image without one.
runtime() {
  container=$(docker create "$1")
  release=$(docker cp "$container:/opt/java/openjdk/release" - 2>/dev/null | tar -xO 2>/dev/null || true)
  docker rm "$container" >/dev/null
  [ -n "$release" ] || return 0
  implementor=$(printf '%s\n' "$release" | sed -n 's/^IMPLEMENTOR="\(.*\)"$/\1/p')
  version=$(printf '%s\n' "$release" | sed -n 's/^SEMANTIC_VERSION="\(.*\)"$/\1/p')
  if [ "$implementor" != "Eclipse Adoptium" ] || [ -z "$version" ]; then
    echo "the Java runtime of $1 does not say it was linked from Eclipse Temurin: name it in deploy/test/sbom.sh" >&2
    return 1
  fi
  purl="pkg:generic/eclipse-temurin@$(printf '%s' "$version" | sed 's/+/%2B/g')"
  printf '    {\n      "bom-ref": "%s",\n      "type": "platform",\n' "$purl"
  printf '      "supplier": {\n        "name": "%s"\n      },\n' "$implementor"
  printf '      "name": "eclipse-temurin",\n      "version": "%s",\n' "$version"
  printf '      "licenses": [\n        {\n          "expression": "GPL-2.0-only WITH Classpath-exception-2.0"\n'
  printf '        }\n      ],\n      "purl": "%s",\n      "properties": [\n        {\n' "$purl"
  printf '          "name": "payments-ledger:AddedBy",\n'
  printf '          "value": "make sbom, from /opt/java/openjdk/release: Trivy does not see the runtime jlink copies"\n'
  printf '        }\n      ]\n    },\n'
}

# The images' files are read by Trivy during this run only, and they are large: removed when it ends, however it ends.
trap 'rm -f "$saved"/*.tar' EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
rm -f "$out"/*.cdx.json "$out"/*.part
docker compose build --quiet api worker simulator web
for image in $images; do
  # The tag compose builds, alone: never the other tags of the same name (a rehearsal's versions, make test-versions).
  docker save --output "$saved/$image.tar" "$image:latest"
  $trivy image --input "/audit/$image.tar" --format cyclonedx --offline-scan --quiet > "$out/$image.part"
  component=$(runtime "$image")
  if [ -n "$component" ]; then
    export component
    awk '{ print } $0 == "  \"components\": [" { print ENVIRON["component"]; added = 1 } END { exit !added }' \
      "$out/$image.part" > "$out/$image.cdx.json" \
      || { echo "the inventory of $image has no list of components to add the Java runtime to" >&2; exit 1; }
    rm -f "$out/$image.part"
  else
    mv "$out/$image.part" "$out/$image.cdx.json"
  fi
done

docker compose --profile test run --rm --no-deps --user 0:0 --entrypoint chown tests "$LEDGER_TEST_USER" /maven
docker compose --profile test run --rm --no-deps tests ./mvnw --batch-mode --no-transfer-progress --quiet -P tests \
  test-compile -Dledger.tests.database=none
$trivy fs --format cyclonedx --offline-scan --quiet --include-dev-deps --skip-dirs '**/target' \
  --skip-dirs web/node_modules /repository > "$out/repository.part"
mv "$out/repository.part" "$out/repository.cdx.json"

for file in "$out"/*.cdx.json; do
  printf '%s: %s components\n' "$file" "$(grep -c '"purl": "pkg:' "$file")"
done
