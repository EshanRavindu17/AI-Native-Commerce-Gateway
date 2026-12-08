CREATE TABLE commerce.catalog_snapshot (
    tenant_id uuid PRIMARY KEY REFERENCES commerce.tenant(id),
    snapshot_at timestamptz NOT NULL,
    valid_until timestamptz NOT NULL CHECK (valid_until > snapshot_at),
    imported_at timestamptz NOT NULL DEFAULT now(),
    digest text NOT NULL
);
ALTER TABLE commerce.variant ADD COLUMN valid_until timestamptz;

-- Restricted to trusted catalog operations staff. The web login keeps its read-only grants.
CREATE ROLE commerce_catalog_importer NOLOGIN;
GRANT USAGE ON SCHEMA commerce TO commerce_catalog_importer;
GRANT SELECT, INSERT, UPDATE ON commerce.catalog_snapshot, commerce.product,
    commerce.variant, commerce.inventory TO commerce_catalog_importer;
CREATE POLICY catalog_import ON commerce.product TO commerce_catalog_importer USING (true) WITH CHECK (true);
CREATE POLICY catalog_import ON commerce.variant TO commerce_catalog_importer USING (true) WITH CHECK (true);
CREATE POLICY catalog_import ON commerce.inventory TO commerce_catalog_importer USING (true) WITH CHECK (true);
