-- Entries that payouts record (ADR 59 to 61). A payout by bank batch moves its money in steps, and each step that
-- moves money is one entry from the payout (origin type payout) of a kind of its own: payout_request takes the money
-- out of the wallet into 2300; payout_cancellation (before any batch) and payout_rejection (the bank refused it) give it
-- back to the wallet, or to 2700 when the wallet no longer takes entries; payout_settlement moves it from 2300 to 1200
-- when the bank paid it; payout_return moves it from 1200 back to the wallet (or 2700) when the bank returned it after
-- paying.
--
-- The ledger knows nothing of the payouts schema: it guarantees what it can about its own rows. These five kinds, and
-- only they, come from a payout; a payout has at most one entry of each kind, however many times the bank repeats an
-- answer; and other schemas can name an entry together with its kind and its origin, so that the payouts schema checks,
-- from its side, that each step names an entry of that very step and payout.

ALTER TABLE ledger.entries DROP CONSTRAINT entries_kind_known;

ALTER TABLE ledger.entries
    ADD CONSTRAINT entries_kind_known CHECK (kind IN ('manual', 'reversal', 'hold_capture', 'incoming_payment',
        'payment_return', 'payout_request', 'payout_cancellation', 'payout_settlement', 'payout_rejection', 'payout_return')),
    ADD CONSTRAINT entries_payout_origin CHECK (
        (kind IN ('payout_request', 'payout_cancellation', 'payout_settlement', 'payout_rejection', 'payout_return'))
        = (origin_type IS NOT DISTINCT FROM 'payout')),
    -- Target of the foreign keys of other schemas that name an entry together with its kind and where it comes from.
    ADD CONSTRAINT entries_kind_origin_key UNIQUE (id, organization_id, kind, origin_id);

-- One entry per step of each payout, whatever the bank repeats.
CREATE UNIQUE INDEX entries_one_per_payout_step ON ledger.entries (origin_id, kind)
    WHERE kind IN ('payout_request', 'payout_cancellation', 'payout_settlement', 'payout_rejection', 'payout_return');
