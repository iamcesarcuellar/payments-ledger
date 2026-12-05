#!/bin/sh
# make test-alert-rules (ADR 212, 216): the observability settings as code, checked without a stack, each by the program
# of its pinned image, with no network: the collector's settings (also with the copy the stack under test adds),
# Prometheus's settings and rules, the alerts' tests with made-up series (every alert fires when its fault is there,
# stays quiet when it is not, and stops once it ends), and Alertmanager's settings. make test-stack runs it first.
set -eu
cd "$(dirname "$0")/../.."

image() {
  awk -v name="$1" '/^x-base-images:/ { inside = 1; next } inside && /^[^ #]/ { exit } inside && $1 == name ":" { print $3 }' compose.yaml
}
observability=$(image observability)
alertmanager=$(image alertmanager)
settings=$PWD/deploy/observability

run() {
  docker run --rm --network none --user "$(id -u):$(id -g)" --volume "$settings:/observability:ro" \
    --workdir /observability "$@"
}

echo "== the collector's settings"
run --entrypoint /otel-lgtm/otelcol-contrib/otelcol-contrib "$observability" validate \
  --config=file:/observability/otelcol.yaml
run --entrypoint /otel-lgtm/otelcol-contrib/otelcol-contrib "$observability" validate \
  --config=file:/observability/otelcol.yaml --config=file:/observability/otelcol-dump.yaml
echo "== Prometheus's settings and rules"
for windows in operating rehearsal; do
  run --volume "$settings/rules:/otel-lgtm/rules:ro" --volume "$settings/windows/$windows.yaml:/otel-lgtm/windows.yaml:ro" \
    --entrypoint /otel-lgtm/prometheus/promtool "$observability" check config prometheus.yaml
done
echo "== the alerts' tests"
run --entrypoint /otel-lgtm/prometheus/promtool "$observability" test rules rules-tests/alerts-test.yaml
echo "== Alertmanager's settings"
run --entrypoint /bin/amtool "$alertmanager" check-config alertmanager.yaml
echo "== Loki's and Tempo's settings"
run --tmpfs "/data:uid=$(id -u),gid=$(id -g)" --entrypoint /otel-lgtm/loki/loki "$observability" \
  -verify-config -config.file=/observability/loki.yaml
# Tempo has no check of its own: it refuses a setting it does not know when it starts, and answers with the settings it
# runs with.
run --tmpfs "/data:uid=$(id -u),gid=$(id -g)" --entrypoint sh "$observability" -c '
  /otel-lgtm/tempo/tempo --config.file=/observability/tempo.yaml > /tmp/tempo.log 2>&1 &
  tries=0
  until curl --silent --fail --output /tmp/settings.yaml http://127.0.0.1:3200/status/config; do
    tries=$((tries + 1))
    if [ "$tries" -ge 60 ] || ! kill -0 $! 2>/dev/null; then
      echo "Tempo did not start with its settings within 60 s:"; cat /tmp/tempo.log; exit 1
    fi
    sleep 1
  done
  section() { sed -n "/^$1:/,/^[a-z]/p" /tmp/settings.yaml; }
  section usage_report | grep -q "^    reporting_enabled: false$" || { echo "Tempo reports its use"; exit 1; }
  section live_store | grep -q "^    max_live_traces_bytes: 64000000$" || { echo "Tempo holds open traces without its bound"; exit 1; }
  if grep -n "/var/tempo" /tmp/settings.yaml; then echo "Tempo writes outside /data, its volume"; exit 1; fi'
echo "  the observability settings hold: the collector's, Prometheus's with both windows, the alerts' tests, Alertmanager's, Loki's and Tempo's"
