CREATE TABLE commerce.catalog_membership (
    tenant_id uuid NOT NULL REFERENCES commerce.tenant(id),
    issuer text NOT NULL,
    subject text NOT NULL,
    PRIMARY KEY (tenant_id, issuer, subject)
);

-- Expose only a membership predicate to the runtime login.
CREATE FUNCTION commerce.is_catalog_member(uuid, text, text) RETURNS boolean
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog
AS 'SELECT EXISTS (SELECT FROM commerce.catalog_membership
                   WHERE tenant_id = $1 AND issuer = $2 AND subject = $3)';
REVOKE ALL ON FUNCTION commerce.is_catalog_member(uuid, text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION commerce.is_catalog_member(uuid, text, text) TO commerce_catalog_reader;
