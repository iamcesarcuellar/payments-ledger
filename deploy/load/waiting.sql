-- How many events of the run still wait, to be published or to be applied by each consumer that takes them: none once the
-- run has caught up. An event a consumer has applied is in its inbox.
SELECT (SELECT count(*) FROM common.outbox WHERE published_at IS NULL)
     + (SELECT count(*)
        FROM (VALUES ('movements-projection', 'ledger.movements.v1'), ('reconciliation-movements', 'ledger.movements.v1'),
                     ('webhooks', 'ledger.payments.v1'), ('webhooks', 'ledger.payouts.v1'),
                     ('webhooks', 'ledger.reconciliation.v1')) AS takes (consumer, topic)
        JOIN common.outbox o ON o.topic = takes.topic
        WHERE o.occurred_at >= to_timestamp(:since / 1000.0)
          AND NOT EXISTS (SELECT 1 FROM common.inbox i WHERE i.consumer = takes.consumer AND i.event_id = o.event_id));
