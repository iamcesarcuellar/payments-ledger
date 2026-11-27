-- Entries that payments record (ADR 35, 37 and 38). An incoming payment is credited by one entry of kind
-- incoming_payment whose origin is the payment; the return of a payment that could not be applied is one entry
-- of kind payment_return whose origin is the return. The return of a completed payment is the capture of a hold
-- (kind hold_capture, from the hold), and that hold comes from the return.
--
-- The ledger knows nothing of the payments schema: it guarantees what it can about its own rows. Each of these
-- kinds comes from an origin of its own type, and at most one entry comes from each payment and from each
-- return, however many times the rail repeats a confirmation. The payments schema names these entries and holds
-- through composite foreign keys on the targets below, so that the database also checks, from that side, that a
-- payment's entry is of its organization and comes from that very payment (and likewise for returns).

ALTER TABLE ledger.entries DROP CONSTRAINT entries_kind_known;

ALTER TABLE ledger.entries
    ADD CONSTRAINT entries_kind_known CHECK (kind IN ('manual', 'reversal', 'hold_capture', 'incoming_payment', 'payment_return')),
    ADD CONSTRAINT entries_incoming_payment_origin CHECK (
        (kind = 'incoming_payment') = (origin_type IS NOT DISTINCT FROM 'incoming_payment')),
    ADD CONSTRAINT entries_payment_return_origin CHECK (
        (kind = 'payment_return') = (origin_type IS NOT DISTINCT FROM 'payment_return')),
    -- Target of the foreign keys of other schemas that name an entry together with where it comes from.
    ADD CONSTRAINT entries_origin_key UNIQUE (id, organization_id, origin_type, origin_id);

-- One entry per payment and one per return, whatever the rail repeats.
CREATE UNIQUE INDEX entries_one_per_payment ON ledger.entries (origin_type, origin_id)
    WHERE kind IN ('incoming_payment', 'payment_return');

-- Target of the foreign keys of other schemas that name a hold together with where it comes from.
ALTER TABLE ledger.holds ADD CONSTRAINT holds_origin_key UNIQUE (id, organization_id, origin_type, origin_id);
