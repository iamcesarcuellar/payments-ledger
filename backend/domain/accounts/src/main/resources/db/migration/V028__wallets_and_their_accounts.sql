-- A wallet and its account always come together, in the group of the holder's kind (ADR 134).
--
-- The wallet service creates the holder, the account and the wallet in one transaction and picks the account's group
-- from the holder's kind. Until now the database only knew half of it: a wallet's account had to exist and be a wallet
-- account (wallets_account_fk), but a wallet account could be committed with no wallet, and a customer's wallet could
-- sit in the merchants' group. Neither a wallet, nor a holder's kind, nor an account's group ever changes, so both are
-- checked when the rows are written: the first when the transaction commits, the second when the wallet is inserted.
CREATE FUNCTION accounts.check_wallet_account() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM accounts.wallets w WHERE w.account_id = NEW.id) THEN
        RAISE EXCEPTION 'wallet account % has no wallet', NEW.id
            USING ERRCODE = 'check_violation', CONSTRAINT = 'accounts_wallet_has_its_wallet';
    END IF;
    RETURN NULL;
END
$$;

CREATE CONSTRAINT TRIGGER accounts_wallet_has_its_wallet AFTER INSERT ON accounts.accounts
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW WHEN (NEW.origin = 'wallet')
    EXECUTE FUNCTION accounts.check_wallet_account();

CREATE FUNCTION accounts.check_wallet_group() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (
            SELECT 1 FROM accounts.holders h, accounts.accounts a JOIN accounts.accounts g ON g.id = a.parent_id
            WHERE h.id = NEW.holder_id AND a.id = NEW.account_id AND g.purpose = h.kind || '_wallets') THEN
        RAISE EXCEPTION 'the account of wallet % is not in the group of its holder''s kind', NEW.id
            USING ERRCODE = 'check_violation', CONSTRAINT = 'wallets_in_their_holder_group';
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER wallets_in_their_holder_group AFTER INSERT ON accounts.wallets
    FOR EACH ROW EXECUTE FUNCTION accounts.check_wallet_group();
