-- What is checked of the product after each run of the load or of the chaos, once nothing waits (ADR 257): one line for
-- each check, "name|what it found", and every one of them must find 0. They read the ledger's own lines, not what the
-- product keeps of them, and cover every organization at once; make invariants, which also passes, asks the product.
\pset format unaligned
\pset tuples_only on
\pset fieldsep '|'

-- The ledger balances: each entry in each of its currencies, and each currency as a whole.
SELECT 'entries that do not balance', count(*)
FROM (SELECT FROM ledger.entry_lines GROUP BY entry_id, currency
      HAVING sum(CASE side WHEN 'debit' THEN amount ELSE -amount END) <> 0) AS found;
SELECT 'currencies whose lines do not add up to zero', count(*)
FROM (SELECT FROM ledger.entry_lines GROUP BY currency
      HAVING sum(CASE side WHEN 'debit' THEN amount ELSE -amount END) <> 0) AS found;

-- No balance below what it may be: what each limited account's lines leave, less what is held.
SELECT 'balances below their limit', count(*)
FROM ledger.balances b
LEFT JOIN (SELECT l.account_id, sum(CASE WHEN l.side = limited.normal_side THEN l.amount ELSE -l.amount END) AS net
           FROM ledger.entry_lines l
           JOIN ledger.balances limited ON limited.account_id = l.account_id
           WHERE limited.balance_constraint = 'non_negative'
           GROUP BY l.account_id) AS lines ON lines.account_id = b.account_id
WHERE b.balance_constraint = 'non_negative' AND coalesce(lines.net, 0) - b.held < 0;

-- Each balance is the sum of its lines, with the deltas not folded into it yet.
WITH lines AS (SELECT account_id, coalesce(sum(amount) FILTER (WHERE side = 'debit'), 0) AS debits,
                      coalesce(sum(amount) FILTER (WHERE side = 'credit'), 0) AS credits
               FROM ledger.entry_lines GROUP BY account_id),
     deltas AS (SELECT account_id, coalesce(sum(amount) FILTER (WHERE side = 'debit'), 0) AS debits,
                       coalesce(sum(amount) FILTER (WHERE side = 'credit'), 0) AS credits
                FROM ledger.balance_deltas GROUP BY account_id)
SELECT 'balances that are not the sum of their lines', count(*)
FROM ledger.balances b
LEFT JOIN lines USING (account_id)
LEFT JOIN deltas USING (account_id)
WHERE b.debits + coalesce(deltas.debits, 0) <> coalesce(lines.debits, 0)
   OR b.credits + coalesce(deltas.credits, 0) <> coalesce(lines.credits, 0);

-- The projection is the ledger: no line missing in it, none of its own, none that differs.
SELECT 'movements that differ from the ledger''s lines', count(*)
FROM ledger.entry_lines l
FULL JOIN ledger.movements m ON m.entry_id = l.entry_id AND m.line_no = l.line_no
WHERE (m.organization_id, m.account_id, m.side, m.amount, m.currency)
      IS DISTINCT FROM (l.organization_id, l.account_id, l.side, l.amount, l.currency);

-- Each event, one effect: every one published and applied by each consumer that takes it, and no fact told twice. That a
-- consumer applies an event once is the key of its inbox.
SELECT 'events never published, or lanes stopped',
       (SELECT count(*) FROM common.outbox WHERE published_at IS NULL)
       + (SELECT count(*) FROM common.outbox_lanes WHERE stopped_at IS NOT NULL);
SELECT 'events a consumer never applied', count(*)
FROM (VALUES ('movements-projection', 'ledger.movements.v1'), ('reconciliation-movements', 'ledger.movements.v1'),
             ('webhooks', 'ledger.payments.v1'), ('webhooks', 'ledger.payouts.v1'),
             ('webhooks', 'ledger.reconciliation.v1')) AS takes (consumer, topic)
JOIN common.outbox o ON o.topic = takes.topic
WHERE NOT EXISTS (SELECT 1 FROM common.inbox i WHERE i.consumer = takes.consumer AND i.event_id = o.event_id);
SELECT 'lines told by more than one event', count(*)
FROM (SELECT FROM common.outbox WHERE event_type = 'movement.recorded'
      GROUP BY message::jsonb -> 'data' ->> 'entryId', message::jsonb -> 'data' ->> 'lineNumber' HAVING count(*) > 1) AS found;

-- One operation, one entry: every entry a client asked for is the answer kept under one of its keys.
SELECT 'entries that are no key''s answer', count(*)
FROM ledger.entries e
WHERE e.kind = 'manual'
  AND NOT EXISTS (SELECT 1 FROM common.idempotency_keys k
                  WHERE k.scope_kind = 'organization' AND k.scope_id = e.organization_id
                    AND k.operation = 'POST /api/v1/entries' AND k.location = '/api/v1/entries/' || e.id);
