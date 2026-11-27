-- A holder's identity document (ADR 40): optional, given when the wallet is created or later, and then fixed.
-- Its type is CC, CE, NIT or PP; its number is stored the one way the ledger writes it (a NIT as its number, a
-- hyphen and the check digit, which the API checks with the DIAN's algorithm). A type and a number belong to one
-- holder of an organization at most. The payments module takes a holder's document as its document key.

ALTER TABLE accounts.holders
    ADD COLUMN document_type   text,
    ADD COLUMN document_number text,
    ADD CONSTRAINT holders_document_type_known CHECK (document_type IN ('cc', 'ce', 'nit', 'pp')),
    ADD CONSTRAINT holders_document_complete CHECK ((document_type IS NULL) = (document_number IS NULL)),
    ADD CONSTRAINT holders_document_number_format CHECK (CASE document_type
        WHEN 'cc' THEN document_number ~ '^[1-9][0-9]{2,9}$'
        WHEN 'ce' THEN document_number ~ '^[1-9][0-9]{2,9}$'
        WHEN 'nit' THEN document_number ~ '^[0-9]{5,15}-[0-9]$'
        WHEN 'pp' THEN document_number ~ '^[A-Z0-9]{5,20}$'
        ELSE true END);

CREATE UNIQUE INDEX holders_document_unique ON accounts.holders (organization_id, document_type, document_number)
    WHERE document_type IS NOT NULL;

-- Holders keep their identity: besides the name, only a document that was missing may be given, once.
DROP TRIGGER holders_keep ON accounts.holders;
CREATE TRIGGER holders_keep AFTER UPDATE OR DELETE ON accounts.holders
    FOR EACH ROW EXECUTE FUNCTION accounts.refuse_changes('name', 'document_type', 'document_number', 'updated_at');

CREATE FUNCTION accounts.give_document_once() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.document_type IS NOT NULL AND (NEW.document_type, NEW.document_number)
            IS DISTINCT FROM (OLD.document_type, OLD.document_number) THEN
        RAISE EXCEPTION 'the document of holder % was given already and does not change', OLD.id
            USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER holders_document_once AFTER UPDATE ON accounts.holders
    FOR EACH ROW EXECUTE FUNCTION accounts.give_document_once();

-- Target of the foreign keys of other schemas that name a wallet of an organization (payment keys, payments).
ALTER TABLE accounts.wallets ADD CONSTRAINT wallets_organization_key UNIQUE (organization_id, id);
