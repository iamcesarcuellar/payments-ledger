# The database back to a copy of it (make chaos-restore, docs/operations/restore.md, ADR 269), as after a mistake, with
# Kafka where it was: its topics hold the events of what the ledger lost, and the consumers' offsets are past the events
# that were on their way to them when the copy was taken. On the stack of the load, whose script (deploy/load/load.sh) reads
# this file, in five moments, at each of which it asks the database (restore.sql) and the invariants:
#   before     after a load, in the middle of which the copy was taken, with the consumers some events behind;
#   restored   the database as it was in the copy, and the product started again;
#   resent     the load's clients have sent everything again, with the keys they had used;
#   recovered  after the procedure for the events: the ones the ledger lost are marked as applied, and each consumer goes
#              back to before the copy;
#   rebuilt    after a rebuild of the movements projection by replay, which the procedure does not make safe.
# It fails when the product does not notice, when a client's transfer is not back, or when the procedure leaves anything
# that does not agree. It leaves everything in target/load/<run>/restore.

workers="stack-worker stack-worker-webhooks stack-worker-reconciliation"
rate=50
# Each consumer, with a topic of facts it takes.
takes="movements-projection ledger.movements.v1
reconciliation-movements ledger.movements.v1
webhooks ledger.payments.v1
webhooks ledger.payouts.v1
webhooks ledger.reconciliation.v1"

# k6 in the background: <the name that starts its keys> <seconds> <its summary> [variable=value...].
offer() {
  key=$1 seconds=$2 summary=$3
  shift 3
  variables=""
  for variable in "$@"; do variables="$variables --env $variable"; done
  docker rm --force "$runner" >/dev/null 2>&1 || true
  # shellcheck disable=SC2086 # the command and its options are separate words on purpose
  $compose run --detach --no-deps --name "$runner" --env "LOAD_RUN=$key" --env "LOAD_RATE=$rate" \
    --env "LOAD_DURATION=${seconds}s" --env LOAD_CUSTOMERS=40 --env LOAD_WEBHOOKS=on --env "LOAD_SUMMARY=$inside/$summary.json" \
    $variables stack-load run --quiet /load/sustained.js >/dev/null
}

offered() {
  status=$(timeout 240 docker wait "$runner") || status=timeout
  docker logs "$runner" > "$folder/k6.log" 2>&1 || true
  docker rm --force "$runner" >/dev/null 2>&1 || true
  case "$status" in
    0 | 99) ;;
    *) fail "the load ended with $status (see $folder/k6.log)" ;;
  esac
}

# How many events of the exercise still wait, to be published or to be applied.
waiting() {
  psql_load --set=since="$began" < deploy/load/waiting.sql
}

# Waits until a command answers 0, at most that many seconds: <seconds> <what to say if it does not> <command>...
until_none() {
  deadline=$(($(date +%s) + $1))
  what=$2
  shift 2
  until [ "$("$@")" = 0 ]; do
    [ "$(date +%s)" -lt "$deadline" ] || fail "$what"
    sleep 1
  done
}

# A moment of the exercise: what the database holds, and what the invariants say, once each can be evaluated.
moment() {
  psql_load < deploy/chaos/restore.sql > "$folder/$1.txt"
  deadline=$(($(date +%s) + 240))
  while :; do
    COMPOSE_PROFILES=stack make --no-print-directory invariants WORKER_SERVICE=stack-worker > "$folder/$1-invariants.json" 2>&1 || true
    case "$(cat "$folder/$1-invariants.json")" in
      *'"rulesNotEvaluable":0,"organizationsBusy":0'*) break ;;
    esac
    [ "$(date +%s)" -lt "$deadline" ] || fail "the invariants could not be evaluated (see $folder/$1-invariants.json)"
    sleep 5
  done
  failing=$(grep -oE '"invariant":"[a-z-]+","status":"fails"' "$folder/$1-invariants.json" | sed 's/"invariant":"\([a-z-]*\)".*/\1/' \
    | sort | uniq -c | awk '{ printf "%s%s in %d organizations", (n++ ? ", " : ""), $2, $1 }')
  echo "${failing:-none}" > "$folder/$1-failing.txt"
  say "  $1: $(awk -F '|' '$2 != 0 { printf "%s%s %s", (n++ ? ", " : ""), $2, $1 }' "$folder/$1.txt"); invariants that fail: ${failing:-none}"
}

# How many of something there were at a moment: <moment> <name>.
found() {
  awk -F '|' -v name="$2" '$1 == name { print $2 }' "$folder/$1.txt"
}

# Each line of each entry that a client of the load asked for, with the key it asked with.
transfers() {
  psql_load --set=run="$key" << 'EOF' | LC_ALL=C sort
SELECT k.idempotency_key, l.account_id, l.side, l.amount
FROM common.idempotency_keys k
JOIN ledger.entries e ON k.location = '/api/v1/entries/' || e.id
JOIN ledger.entry_lines l ON l.entry_id = e.id
WHERE k.idempotency_key LIKE :'run' || ':%';
EOF
}

# A program of Kafka's, in its container: <program> <arguments>...
kafka_tool() {
  program=$1
  shift
  $compose exec -T --env KAFKA_HEAP_OPTS=-Xmx128m stack-kafka "/opt/kafka/bin/$program" --bootstrap-server localhost:9092 "$@" < /dev/null
}

copy_database() {
  $compose exec -T stack-database pg_dump --username=ledger --dbname=ledger --format=custom "$@" < /dev/null
}

folder=$results/$LOAD_RUN/restore
rm -rf "$folder"
mkdir -p "$folder"
inside=/results/${folder#"$results"/}
paused=""
# Nothing of the copies is kept, nor k6's own summaries, which hold the tokens of the load's organizations.
trap 'for each in $paused; do docker unpause "payments-ledger-$each-1" >/dev/null 2>&1 || true; done; docker rm --force "$runner" >/dev/null 2>&1 || true; rm -f "$folder"/*.dump "$folder/prepared.json" "$folder/before.json" "$folder/resent.json"' EXIT
say "restore: the database back to a copy of it, with Kafka where it was"
sh deploy/load/machine.sh > "$folder/machine.json"

# The organizations the load moves money between, each with a destination for its webhooks.
offer "$LOAD_RUN-prepared" 2 prepared
offered

key=$LOAD_RUN-restore
began=$(now)
offer "$key" 40 before "LOAD_LEDGER=$inside/prepared.json"
deadline=$(($(date +%s) + 120))
until [ "$(psql_load -c "SELECT count(*) FROM common.outbox WHERE occurred_at >= to_timestamp($began / 1000.0)")" -ge 1000 ]; do
  [ "$(date +%s)" -lt "$deadline" ] || fail "the load did not begin"
  sleep 0.5
done
# The copy is taken while the consumers are some events behind, as they may be at any moment.
for each in $workers; do docker pause "payments-ledger-$each-1" >/dev/null; paused="$paused $each"; done
until [ "$(waiting)" -ge 200 ]; do
  [ "$(date +%s)" -lt "$deadline" ] || fail "the consumers did not fall behind"
  sleep 0.2
done
copied=$(now)
copy_database --exclude-schema=rail --exclude-schema=bank --exclude-schema=receiver > "$folder/copy.dump"
for each in $workers; do docker unpause "payments-ledger-$each-1" >/dev/null; done
paused=""
offered
quiet "$began" > /dev/null
moment before
transfers > "$folder/transfers-before.txt"

# The database, as it was in the copy; what the rail, the bank and the receiver keep is theirs, and is kept.
# shellcheck disable=SC2086 # the command and the services are separate words on purpose
$compose stop $java_services >/dev/null 2>&1
copy_database --schema=rail --schema=bank --schema=receiver > "$folder/others.dump"
$compose exec -T stack-database pg_restore --username=ledger --dbname=postgres --create --clean --if-exists --exit-on-error \
  < "$folder/copy.dump"
$compose exec -T stack-database pg_restore --username=ledger --dbname=ledger --exit-on-error < "$folder/others.dump"
# shellcheck disable=SC2086 # the command and the services are separate words on purpose
$compose up --detach --wait --no-deps $java_services >/dev/null 2>&1
restored=$(now)
until_none 120 "the relay did not publish what the copy had to publish" \
  psql_load -c "SELECT count(*) FROM common.outbox WHERE published_at IS NULL"
moment restored

# The clients send again what they had sent, with the same keys.
offer "$key" 42 resent "LOAD_LEDGER=$inside/prepared.json"
offered
quiet "$restored" > /dev/null
moment resent
transfers > "$folder/transfers-resent.txt"
missing=$(LC_ALL=C comm -23 "$folder/transfers-before.txt" "$folder/transfers-resent.txt" | wc -l)
say "  of the $(($(wc -l < "$folder/transfers-before.txt") / 2)) transfers the clients had been answered, $((missing / 2)) are not in the ledger after they sent them again"

# The procedure, with the consumers stopped: 1, each event Kafka holds since the copy that the ledger does not have is marked
# as applied by each consumer that takes it; 2, each consumer goes back to a minute before the copy, so that it reads again
# what was on its way; what it had applied, its inbox leaves out.
# shellcheck disable=SC2086 # the command and the workers are separate words on purpose
$compose stop $workers >/dev/null 2>&1
since=$((copied - 60000))
{
  echo "CREATE TEMPORARY TABLE told (topic text, event_id uuid, event_type text, occurred_at timestamptz);"
  echo "COPY told FROM STDIN;"
  echo "$takes" | awk '{ print $2 }' | sort -u | while read -r topic; do
    kafka_tool kafka-console-consumer.sh --topic "$topic" --from-beginning --timeout-ms 8000 2>/dev/null \
      | sed -n "s/^{\"id\":\"\([^\"]*\)\",\"type\":\"\([^\"]*\)\",\"schemaVersion\":[0-9]*,\"occurredAt\":\"\([^\"]*\)\".*/$topic\t\1\t\2\t\3/p"
  done
  echo '\.'
  cat << EOF
WITH marked AS (
    INSERT INTO common.inbox (consumer, event_id, event_type, processed_at)
    SELECT DISTINCT takes.consumer, told.event_id, told.event_type, now()
    FROM told
    JOIN (VALUES $(echo "$takes" | awk '{ printf "%s(\047%s\047, \047%s\047)", (NR > 1 ? ", " : ""), $1, $2 }')) AS takes (consumer, topic) USING (topic)
    WHERE told.occurred_at >= to_timestamp($since / 1000.0)
      AND NOT EXISTS (SELECT 1 FROM common.outbox o WHERE o.event_id = told.event_id)
    ON CONFLICT DO NOTHING
    RETURNING event_id)
SELECT count(DISTINCT event_id) FROM marked;
EOF
} | psql_load > "$folder/marked.txt"
echo "$takes" | while read -r consumer topic; do
  kafka_tool kafka-consumer-groups.sh --group "ledger.$consumer" --topic "$topic" --reset-offsets --execute \
    --to-datetime "$(date -u -d "@$((since / 1000))" +%Y-%m-%dT%H:%M:%S.000Z)" > "$folder/offsets-$consumer-$topic.txt" 2>&1 \
    || { cat "$folder/offsets-$consumer-$topic.txt" >&2; fail "the offsets of $consumer could not be changed"; }
done
# shellcheck disable=SC2086 # the command and the workers are separate words on purpose
$compose up --detach --wait --no-deps $workers >/dev/null 2>&1
until_none 180 "events are still not applied after the procedure" waiting
moment recovered
say "  the procedure marked $(cat "$folder/marked.txt") events that the ledger does not have"

# A rebuild by replay reads every event Kafka holds, the ones the ledger lost among them.
generation=$(psql_load -c "SELECT generation FROM ledger.movements_projection")
COMPOSE_PROFILES=stack make --no-print-directory projection-rebuild WORKER_SERVICE=stack-worker > "$folder/rebuild.json" 2>&1 \
  || fail "the projection could not be rebuilt (see $folder/rebuild.json)"
until_none 240 "the rebuild did not end" \
  psql_load -c "SELECT count(*) FROM ledger.movements_projection WHERE status <> 'ready' OR generation = $generation"
moment rebuilt

{
  printf '{"run": "%s", "rate": %d, "began": %d, "copied": %d, "restored": %d,\n' "$LOAD_RUN" "$rate" "$began" "$copied" "$restored"
  printf ' "transfers": %d, "transfersMissing": %d, "eventsMarked": %d' "$(($(wc -l < "$folder/transfers-before.txt") / 2))" \
    "$((missing / 2))" "$(cat "$folder/marked.txt")"
  for each in before restored resent recovered rebuilt; do
    printf ',\n "%s": {"failing": "%s", "counts": {' "$each" "$(cat "$folder/$each-failing.txt")"
    awk -F '|' '{ printf "%s\"%s\": %s", (NR > 1 ? ", " : ""), $1, $2 }' "$folder/$each.txt"
    printf '}}'
  done
  printf '}\n'
} > "$folder/figures.json"

[ "$(cat "$folder/before-failing.txt")" = none ] || fail "the invariants failed before the restore"
[ "$(found restored 'lines without their movement')" -eq 0 ] || [ "$(cat "$folder/restored-failing.txt")" != none ] \
  || fail "the projection lacks movements after the restore, and no invariant noticed"
[ "$missing" -eq 0 ] || fail "transfers the clients sent again are not in the ledger (see $folder)"
[ "$(cat "$folder/recovered-failing.txt")" = none ] || fail "the procedure left an invariant failing"
for each in 'lines without their movement' 'movements without their line' 'events published that a consumer has not applied'; do
  [ "$(found recovered "$each")" -eq 0 ] || fail "the procedure left $(found recovered "$each") $each"
done
say "The exercise ended: this stack's data is only good to be removed (make load-down)"
