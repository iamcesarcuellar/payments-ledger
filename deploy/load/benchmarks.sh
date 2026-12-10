#!/bin/sh
# make benchmarks (docs/performance/README.md, ADR 259): what the money path does inside the process, measured with JMH in
# the tests' container, within its 3 GB of memory. It compiles the module backend/benchmarks, which no image carries, and
# leaves in target/benchmarks/<run> every figure with its error (results.json) and the sheet of the machine.
#   BENCHMARKS=<regex>          only the benchmarks whose name it finds;
#   BENCHMARK_OPTIONS=<options> options of JMH's own, over the ones each benchmark declares (as "-f 1 -wi 1 -i 1", to try it).
# Nothing else of this project should run meanwhile: what else takes the processor shows in the figures.
set -eu
cd "$(dirname "$0")/../.."

LEDGER_TEST_USER=${LEDGER_TEST_USER:-$(id -u):$(id -g)}
export LEDGER_TEST_USER
run=${BENCHMARK_RUN:-$(date -u +%Y%m%dT%H%M%SZ)}
results=target/benchmarks/$run
started=$(date +%s)
mkdir -p "$results"
sh deploy/load/machine.sh > "$results/machine.json"

docker compose --profile test run --rm --no-deps --user 0:0 --entrypoint chown tests "$LEDGER_TEST_USER" /maven
docker compose --profile test run --rm --no-deps tests ./mvnw --batch-mode --no-transfer-progress --quiet -P benchmarks \
  -pl benchmarks -am package -DskipTests
# shellcheck disable=SC2086 # JMH's options and the benchmarks' patterns are separate words on purpose
docker compose --profile test run --rm --no-deps --volume "$PWD/$results:/results" tests java -XX:+UseSerialGC -Xmx256m \
  --sun-misc-unsafe-memory-access=allow -cp 'benchmarks/target/classes:benchmarks/target/lib/*' org.openjdk.jmh.Main \
  -foe true -prof gc -rf json -rff /results/results.json ${BENCHMARK_OPTIONS:-} ${BENCHMARKS:-} > "$results/output.txt" \
  || { tail -n 40 "$results/output.txt" >&2; exit 1; }

# Each benchmark's mean, its error (the half of an interval of 99.9 % confidence) and what one call allocates.
awk '$1 == "Benchmark" { inside = 1 } inside && $1 !~ /:gc\.(alloc\.rate|count|time)$/' "$results/output.txt"
echo "The benchmarks took $(($(date +%s) - started)) s: $results"
