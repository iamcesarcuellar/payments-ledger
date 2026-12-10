#!/bin/sh
# The check of the stack's logs (ADR 179), after the end-to-end tests and before the stack under test is removed: no line
# that its services wrote carries a secret, a token, a password, a cookie, an identity document or a bank account number
# that the run used. It looks for the values themselves:
#   - the stack's own secrets, as its containers got them: passwords, the keys that seal secrets, the rail's signing
#     secret and the worker's operations token;
#   - the documents, document keys, payers' accounts and destination accounts in the stack's database;
#   - the tokens, passwords, cookies and once-shown secrets that the tests noted in the folder they were given.
# A value is looked for as a whole word, when it has eight characters or more and is not a plain word, which would be
# found in any text. The check names the log and the line where it found one, never the value, and fails if it found any.
# Given the stack's observability container, it also searches what the services sent it as telemetry, kept there before
# any sampling (ADR 215): every attribute of every span, every label of every metric and every log record. That copy is
# protobuf, not text: there a value is looked for as its bytes, wherever they are, since the bytes around a string are
# the encoding's own and may be letters or digits.
# Usage: sh deploy/test/logs.sh <folder of the services' logs> <folder of the values the tests noted> [<container>]
# With LOGS_FROM=cluster it checks the logs of the local cluster's workloads instead (make test-cluster, ADR 203): the
# secrets are read from the Secret those workloads take them from, the data from the cluster's database.
set -eu
cd "$(dirname "$0")/../.."

logs=$1
noted=$2
telemetry=${3:-}
from=${LOGS_FROM:-stack}
stack="docker compose --profile stack"
services="stack-database stack-kafka stack-migrate stack-simulator-migrate stack-simulator stack-api stack-api-2 stack-worker stack-worker-webhooks stack-worker-reconciliation stack-web"
if [ "$from" = cluster ]; then
  . deploy/cluster/env.sh
fi
values=$(mktemp)
trap 'rm -f "$values" "$values.secrets" "$values.data" "$values.noted"' EXIT

# 1. The stack's own secrets. A list of keys is written id:key,id:key; only the keys are secret.
own_secrets() {
  if [ "$from" = cluster ]; then
    # Every value of the Secret is a secret; one whose name ends in -keys is a list of keys.
    kubectl --namespace "$namespace" get secret "$example_secret" \
      --output go-template='{{range $name, $value := .data}}{{$name}}={{$value | base64decode}}{{"\n"}}{{end}}' | awk '
      { name = substr($0, 1, index($0, "=") - 1); value = substr($0, index($0, "=") + 1) }
      name ~ /-keys$/ { n = split(value, keys, ","); for (i = 1; i <= n; i++) print substr(keys[i], index(keys[i], ":") + 1); next }
      { print value }'
    return
  fi
  for id in $($stack ps --all --quiet $services); do
    docker inspect --format '{{range .Config.Env}}{{println .}}{{end}}' "$id"
  done | awk '
    { name = substr($0, 1, index($0, "=") - 1); value = substr($0, index($0, "=") + 1) }
    name ~ /_KEYS$/ { n = split(value, keys, ","); for (i = 1; i <= n; i++) print substr(keys[i], index(keys[i], ":") + 1); next }
    name ~ /(PASSWORD|SECRET|OPERATIONSTOKEN)$/ { print value }'
}
own_secrets > "$values.secrets"

query() {
  if [ "$from" = cluster ]; then
    kubectl --namespace "$namespace" exec -i postgresql-0 --container postgresql -- \
      psql --quiet --username=ledger --dbname=ledger -At -c "$1"
  else
    $stack exec -T stack-database psql --quiet --username=ledger --dbname=ledger -At -c "$1"
  fi
}

# 2. The people's data the run left in the stack's database.
query "
  SELECT document_number FROM accounts.holders WHERE document_number IS NOT NULL
  UNION SELECT account_number FROM payouts.destinations
  UNION SELECT holder_document_number FROM payouts.destinations
  UNION SELECT key_value FROM payments.wallet_keys WHERE key_type = 'document'
  UNION SELECT key_value FROM payments.incoming_payments WHERE key_type = 'document'
  UNION SELECT debtor_account FROM payments.incoming_payments WHERE debtor_account IS NOT NULL
  UNION SELECT key_value FROM rail.directory_keys WHERE key_type = 'document'
  UNION SELECT debtor_account FROM rail.transfers
  UNION SELECT account_number FROM bank.transactions
  UNION SELECT creditor_id FROM bank.transactions WHERE creditor_id IS NOT NULL" > "$values.data"

# 3. What the tests noted; a run whose tests noted nothing leaves no folder (only the demo data, say).
: > "$values.noted"
if [ -d "$noted" ]; then
  find "$noted" -type f -name '*.txt' -exec cat {} + > "$values.noted"
  [ -s "$values.noted" ] || { echo "The tests' folder of noted values is empty: $noted" >&2; exit 1; }
fi

for source in secrets data; do
  if [ ! -s "$values.$source" ]; then
    echo "The check of the logs found none of the $from's $source to look for: it would prove nothing." >&2
    exit 1
  fi
done
searched() {
  awk 'length($0) >= 8 && $0 !~ /^[A-Za-z]+$/' "$@" | sort -u
}
searched "$values.secrets" "$values.data" "$values.noted" > "$values"
count="$(searched "$values.secrets" | wc -l | tr -d ' ') of the $from's secrets, $(searched "$values.noted" | wc -l | tr -d ' ') noted by its tests and $(searched "$values.data" | wc -l | tr -d ' ') documents and accounts in its database"

found=$(grep -rnoFw -f "$values" "$logs" | awk -F: '{print "  " $1 ":" $2 ": a value the run used, of " length($3) " characters"}' || true)
where="logs"
if [ -n "$telemetry" ]; then
  # The collector writes what it receives as it comes; each kind must hold something, or the search proves nothing.
  files="/tmp/telemetry-traces.binpb /tmp/telemetry-metrics.binpb /tmp/telemetry-logs.binpb"
  sizes=$(docker exec "$telemetry" wc -c $files) || { echo "The telemetry kept by $telemetry cannot be read." >&2; exit 1; }
  if echo "$sizes" | awk '$2 != "total" && $1 == 0 { empty = 1 } END { exit !empty }'; then
    echo "The telemetry kept before sampling has an empty kind: it would prove nothing: $sizes" >&2
    exit 1
  fi
  # The search must find what is meant to be there: the organizations' identifiers, which the consumers' log records
  # name. One that finds none of them cannot read the copy, and would prove nothing.
  known=$(query "SELECT id::text FROM identity.organizations" \
    | docker exec -i "$telemetry" grep -acF -f /dev/stdin /tmp/telemetry-logs.binpb || true)
  if [ "${known:-0}" -eq 0 ]; then
    echo "The search of the telemetry found no organization's identifier in its log records: it cannot read the copy." >&2
    exit 1
  fi
  sent=$(docker exec -i "$telemetry" grep -aboF -f /dev/stdin $files < "$values" \
    | awk -F: '{print "  telemetry " $1 ", at byte " $2 ": a value the run used, of " length($3) " characters"}' || true)
  found=$(printf '%s\n%s\n' "$found" "$sent" | sed '/^$/d')
  where="logs and telemetry ($(echo "$sizes" | awk '$2 == "total" { printf "%.0f MB of traces, metrics and logs before sampling", $1 / 1048576 }'))"
fi
if [ -n "$found" ]; then
  echo "The $from's $where carry values the run used (ADR 179, 215):"
  echo "$found"
  exit 1
fi

# 4. On the stack under test, every line the Java services wrote is one JSON object, and the trace's identifiers a line
# carries are whole (ADR 9); every line of a consumer, written while it processes an event, carries them.
shape=""
if [ "$from" = stack ]; then
  java=""
  for service in stack-migrate stack-simulator-migrate stack-simulator stack-api stack-api-2 stack-worker \
    stack-worker-webhooks stack-worker-reconciliation; do
    [ ! -f "$logs/$service.log" ] || java="$java $logs/$service.log"
  done
  [ -n "$java" ] || { echo "The check of the logs found none of the Java services' logs in $logs." >&2; exit 1; }
  # Each line is the service's name, then the time Docker noted when asked for it, then what the service wrote.
  # shellcheck disable=SC2086 # the services' logs are separate words on purpose
  malformed=$(awk '
    FNR == 1 { name = FILENAME; sub(/.*\//, "", name) }
    { line = $0; sub(/^[^|]*\| /, "", line)
      if (line ~ /^[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]T[^ ]*Z /) sub(/^[^ ]* /, "", line) }
    line !~ /^\{"@timestamp":"[^"]+",.*"message":".*\}$/ { print "  " name ":" FNR ": not one JSON object"; next }
    line ~ /"traceId"/ && !(match(line, /"traceId":"[0-9a-f]+","spanId":"[0-9a-f]+"/) && RLENGTH == 72) {
      print "  " name ":" FNR ": a trace or span identifier that is not whole"; next }
    line ~ /"logger":"[^"]*\.events\.EventProcessor"/ && line !~ /"traceId"/ {
      print "  " name ":" FNR ": a line of a consumer without its trace" }' $java | head -n 20)
  if [ -n "$malformed" ]; then
    echo "The Java services' logs are not each a JSON object with whole trace identifiers (ADR 9):"
    echo "$malformed"
    exit 1
  fi
  # shellcheck disable=SC2086 # the services' logs are separate words on purpose
  shape="; the Java services' $(cat $java | wc -l | tr -d ' ') lines are each a JSON object, and the $(cat $java | grep -c '"traceId"') written within a trace carry its identifiers, whole, every line of a consumer among them"
fi
echo "  the $from's $where carry none of the values the run used: $count$shape"
