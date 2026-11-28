-- Reading entries by their operation, and an organization's movements by time (ADR 117, 118).
--
-- 1. The entry list filters by origin (the operation an entry comes from), and the trail of an operation reads every
--    entry of its origins: payments, returns, holds, payouts and reconciliation adjustments. Until now only one entry per
--    payment, return, payout step and adjustment had an index of its origin; the captures of a hold (origin hold) had none.
CREATE INDEX entries_origin_idx ON ledger.entries (organization_id, origin_type, origin_id, id);

-- 2. The dashboard's activity reads an organization's movements of the last thirty days from the projection. The
--    projection is derived data, deleted and rebuilt from its topic; the index is rebuilt with it.
CREATE INDEX movements_organization_time_idx ON ledger.movements (organization_id, recorded_at);
