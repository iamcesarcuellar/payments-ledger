-- What the database holds, and what of it does not agree with the rest, at a moment of the exercise of a restore
-- (deploy/chaos/restore.sh): one line for each, "name|count". The rail's, the bank's and the webhooks' receiver's tables
-- are those of others, which do not go back with the ledger.
\pset format unaligned
\pset tuples_only on
\pset fieldsep '|'
SELECT 'entries', count(*) FROM ledger.entries;
SELECT 'events', count(*) FROM common.outbox;
SELECT 'seals', count(*) FROM ledger.seals;
SELECT 'incoming payments', count(*) FROM payments.incoming_payments;
SELECT 'lines without their movement', count(*)
FROM ledger.entry_lines l
WHERE NOT EXISTS (SELECT 1 FROM ledger.movements m WHERE m.entry_id = l.entry_id AND m.line_no = l.line_no);
SELECT 'movements without their line', count(*)
FROM ledger.movements m
WHERE NOT EXISTS (SELECT 1 FROM ledger.entry_lines l WHERE l.entry_id = m.entry_id AND l.line_no = m.line_no);
SELECT 'events not published', count(*) FROM common.outbox WHERE published_at IS NULL;
SELECT 'events published that a consumer has not applied', count(*)
FROM (VALUES ('movements-projection', 'ledger.movements.v1'), ('reconciliation-movements', 'ledger.movements.v1'),
             ('webhooks', 'ledger.payments.v1'), ('webhooks', 'ledger.payouts.v1'),
             ('webhooks', 'ledger.reconciliation.v1')) AS takes (consumer, topic)
JOIN common.outbox o ON o.topic = takes.topic
WHERE o.published_at IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM common.inbox i WHERE i.consumer = takes.consumer AND i.event_id = o.event_id);
SELECT 'webhooks received of events the ledger does not have', count(DISTINCT r.event_id)
FROM receiver.received r
WHERE r.event_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM common.outbox o WHERE o.event_id::text = r.event_id);
SELECT 'webhooks received more than once', count(*)
FROM (SELECT FROM receiver.received WHERE answered_status BETWEEN 200 AND 299 GROUP BY receiver, event_id HAVING count(*) > 1) AS found;
SELECT 'transfers settled by the rail that the ledger does not have', count(*)
FROM rail.transfers t
WHERE t.status = 'settled' AND NOT EXISTS (SELECT 1 FROM payments.incoming_payments p WHERE p.end_to_end_id = t.end_to_end_id);
