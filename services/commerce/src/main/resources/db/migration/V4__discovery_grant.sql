CREATE TABLE commerce.discovery_grant (
    tenant_id uuid NOT NULL,
    issuer text NOT NULL,
    subject text NOT NULL,
    expires_at timestamptz NOT NULL,
    PRIMARY KEY (tenant_id, issuer, subject),
    FOREIGN KEY (tenant_id, issuer, subject) REFERENCES commerce.catalog_membership ON DELETE CASCADE
);
CREATE FUNCTION commerce.may_use_discovery(uuid,text,text) RETURNS boolean
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog
AS 'SELECT EXISTS (SELECT FROM commerce.discovery_grant WHERE tenant_id=$1 AND issuer=$2 AND subject=$3
                    AND expires_at > statement_timestamp())';
REVOKE ALL ON FUNCTION commerce.may_use_discovery(uuid,text,text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION commerce.may_use_discovery(uuid,text,text) TO commerce_catalog_reader;
