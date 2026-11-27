-- Entries that reconciliation records (ADR 94). The difference reconciliation finds between the rail's clearing account
-- and the rail's settlement file is settled, once a member proposed it and another approved it, by one entry of kind
-- reconciliation_adjustment whose origin is that approved resolution (origin type reconciliation_resolution).
--
-- The ledger knows nothing of the reconciliation schema: it guarantees what it can about its own rows. This kind, and
-- only it, comes from a resolution; a resolution has at most one entry, however many times its approval is sent; and the
-- reconciliation schema names the entry together with its organization and origin, so that it checks, from its side,
-- that the entry comes from that very resolution.

ALTER TABLE ledger.entries DROP CONSTRAINT entries_kind_known;

ALTER TABLE ledger.entries
    ADD CONSTRAINT entries_kind_known CHECK (kind IN ('manual', 'reversal', 'hold_capture', 'incoming_payment',
        'payment_return', 'payout_request', 'payout_cancellation', 'payout_settlement', 'payout_rejection', 'payout_return',
        'reconciliation_adjustment')),
    ADD CONSTRAINT entries_reconciliation_adjustment_origin CHECK (
        (kind = 'reconciliation_adjustment') = (origin_type IS NOT DISTINCT FROM 'reconciliation_resolution'));

-- One entry per resolution, whatever is repeated.
CREATE UNIQUE INDEX entries_one_per_resolution ON ledger.entries (origin_id) WHERE kind = 'reconciliation_adjustment';
