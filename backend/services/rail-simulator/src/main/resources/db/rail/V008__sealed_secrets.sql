-- What the simulator keeps sealed is refused when it is not (ADR 173, 174): every participant enrolled by a ledger has
-- its key, sealed, and a receiver's secret is sealed. The migration before this one sealed those kept as they were.
ALTER TABLE rail.participants
    ADD CONSTRAINT participants_key_sealed CHECK (
        (kind = 'ledger') = (signing_key IS NOT NULL)
        AND (signing_key IS NULL OR signing_key ~ '^v1\.[a-z0-9][a-z0-9-]{0,31}\.[A-Za-z0-9_-]{38,}$'));

ALTER TABLE receiver.receivers
    ADD CONSTRAINT receivers_secret_sealed CHECK (
        secret IS NULL OR secret ~ '^v1\.[a-z0-9][a-z0-9-]{0,31}\.[A-Za-z0-9_-]{38,}$');
