-- Every organization keeps at least one owner (ADR 134).
--
-- The services lock the organization's row before any change of membership and refuse to remove or demote its last
-- owner. Until now nothing in the database said so: an organization could be committed with no owner, or lose its last
-- one to an UPDATE or a DELETE that went around the services. The check runs when the transaction commits, so a change of
-- hands (the new owner promoted, the old one demoted) may pass through a moment with two owners or none inside it.
CREATE FUNCTION identity.check_organization_has_owner() RETURNS trigger
    LANGUAGE plpgsql AS $$
DECLARE
    organization uuid;
BEGIN
    IF TG_TABLE_NAME = 'organizations' THEN
        organization := NEW.id;
    ELSE
        organization := OLD.organization_id;
    END IF;
    IF EXISTS (SELECT 1 FROM identity.organizations o WHERE o.id = organization)
            AND NOT EXISTS (SELECT 1 FROM identity.memberships m
                WHERE m.organization_id = organization AND m.role = 'owner') THEN
        RAISE EXCEPTION 'organization % has no owner', organization
            USING ERRCODE = 'check_violation', CONSTRAINT = TG_NAME;
    END IF;
    RETURN NULL;
END
$$;

CREATE CONSTRAINT TRIGGER organizations_have_an_owner AFTER INSERT ON identity.organizations
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION identity.check_organization_has_owner();
CREATE CONSTRAINT TRIGGER memberships_keep_an_owner AFTER UPDATE OF role, organization_id OR DELETE ON identity.memberships
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION identity.check_organization_has_owner();
