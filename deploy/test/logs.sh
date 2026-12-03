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
# Usage: sh deploy/test/logs.sh <folder of the services' logs> <folder of the values the tests noted>
# With LOGS_FROM=cluster it checks the logs of the local cluster's workloads instead (make test-cluster, ADR 203): the
# secrets are read from the Secret those workloads take them from, the data from the cluster's database.
set -eu
cd "$(dirname "$0")/../.."

logs=$1
noted=$2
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
if [ -n "$found" ]; then
  echo "The $from's logs carry values the run used (ADR 179):"
  echo "$found"
  exit 1
fi
echo "  the $from's logs carry none of the values the run used: $count"
