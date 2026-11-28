-- Rules of payments and keys that a NULL got past, and what a key's steps set, kept once set (ADR 134).
--
-- A CHECK passes when its expression is NULL:
-- 1. An accepted payment with no amount passed incoming_payments_accepted_shape (NULL BETWEEN ... is NULL).
-- 2. A rule of the form (state) = (a IS NOT NULL AND b IS NOT NULL) let a key outside that state carry one of the two:
--    a key that is active with a refusal, or with a cancellation requested and no one who asked for it.
-- 3. uuid_extract_timestamp answers NULL for an identifier that is neither version 1 nor 7, so such a row passed with
--    any instant.
ALTER TABLE payments.incoming_payments
    DROP CONSTRAINT incoming_payments_accepted_shape,
    ADD CONSTRAINT incoming_payments_accepted_shape CHECK (status IN ('received', 'rejected')
        OR (wallet_id IS NOT NULL AND account_id IS NOT NULL AND currency = 'COP' AND amount IS NOT NULL
            AND amount BETWEEN 1 AND 999999999999999)),
    DROP CONSTRAINT incoming_payments_received_at_is_id_time,
    ADD CONSTRAINT incoming_payments_received_at_is_id_time
        CHECK (received_at IS NOT DISTINCT FROM uuid_extract_timestamp(id));

ALTER TABLE payments.wallet_keys
    DROP CONSTRAINT wallet_keys_cancelling,
    ADD CONSTRAINT wallet_keys_cancelling CHECK (
        (status IN ('cancelling', 'cancelled')) = (cancel_requested_at IS NOT NULL)
        AND (status IN ('cancelling', 'cancelled')) = (cancelled_by IS NOT NULL)),
    DROP CONSTRAINT wallet_keys_refused,
    ADD CONSTRAINT wallet_keys_refused CHECK (
        (status = 'refused') = (refused_at IS NOT NULL) AND (status = 'refused') = (refusal IS NOT NULL)),
    DROP CONSTRAINT wallet_keys_created_at_is_id_time,
    ADD CONSTRAINT wallet_keys_created_at_is_id_time CHECK (created_at IS NOT DISTINCT FROM uuid_extract_timestamp(id));

ALTER TABLE payments.payment_returns
    DROP CONSTRAINT payment_returns_requested_at_is_id_time,
    ADD CONSTRAINT payment_returns_requested_at_is_id_time
        CHECK (requested_at IS NOT DISTINCT FROM uuid_extract_timestamp(id));

ALTER TABLE payments.payment_refunds
    DROP CONSTRAINT payment_refunds_requested_at_is_id_time,
    ADD CONSTRAINT payment_refunds_requested_at_is_id_time
        CHECK (requested_at IS NOT DISTINCT FROM uuid_extract_timestamp(id));

-- 4. A key moves once from step to step (move_key_once), but what a step set could be written again while the key stayed
--    in its state. Now each of those columns, once set, never changes.
CREATE FUNCTION payments.keep_set_once() RETURNS trigger
    LANGUAGE plpgsql AS $$
DECLARE
    field text;
BEGIN
    FOREACH field IN ARRAY TG_ARGV LOOP
        IF to_jsonb(OLD) -> field <> 'null'::jsonb
                AND (to_jsonb(NEW) -> field) IS DISTINCT FROM (to_jsonb(OLD) -> field) THEN
            RAISE EXCEPTION 'in %.% % is set once and never changes', TG_TABLE_SCHEMA, TG_TABLE_NAME, field
                USING ERRCODE = 'restrict_violation';
        END IF;
    END LOOP;
    RETURN NULL;
END
$$;

CREATE TRIGGER wallet_keys_set_once AFTER UPDATE ON payments.wallet_keys
    FOR EACH ROW EXECUTE FUNCTION payments.keep_set_once('activated_at', 'refused_at', 'refusal');
