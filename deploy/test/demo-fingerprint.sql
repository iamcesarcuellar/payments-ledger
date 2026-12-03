-- What the demo data left, organization by organization (make test-stack and make test-cluster): a second load of the
-- demo must leave the same line. Per organization: entries/the sum of their lines/holds/payments/payouts/webhooks/
-- settlement files/differences/tokens.
SELECT string_agg(name || ' ' || counts, '; ' ORDER BY name) FROM (
  SELECT o.name, concat_ws('/',
    (SELECT count(*) FROM ledger.entries e WHERE e.organization_id = o.id),
    (SELECT coalesce(sum(l.amount), 0) FROM ledger.entry_lines l WHERE l.organization_id = o.id),
    (SELECT count(*) FROM ledger.holds h WHERE h.organization_id = o.id),
    (SELECT count(*) FROM payments.incoming_payments p WHERE p.organization_id = o.id),
    (SELECT count(*) FROM payouts.payouts p WHERE p.organization_id = o.id),
    (SELECT count(*) FROM webhooks.endpoints w WHERE w.organization_id = o.id),
    (SELECT count(*) FROM reconciliation.files f WHERE f.organization_id = o.id),
    (SELECT count(*) FROM reconciliation.differences d WHERE d.organization_id = o.id),
    (SELECT count(*) FROM identity.api_tokens t WHERE t.organization_id = o.id)) AS counts
  FROM identity.organizations o WHERE o.name LIKE 'Demo %') demo;
