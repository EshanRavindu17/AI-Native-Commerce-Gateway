CREATE SCHEMA commerce;

-- The deployment provisions a separate login and grants it this read-only role.
CREATE ROLE commerce_catalog_reader NOLOGIN NOBYPASSRLS;
GRANT USAGE ON SCHEMA commerce TO commerce_catalog_reader;

CREATE TABLE commerce.tenant (
    id uuid PRIMARY KEY,
    name text NOT NULL CHECK (btrim(name) <> '')
);

CREATE TABLE commerce.product (
    tenant_id uuid NOT NULL REFERENCES commerce.tenant(id),
    id uuid NOT NULL,
    title text NOT NULL CHECK (btrim(title) <> ''),
    category text NOT NULL,
    merchant_url text NOT NULL,
    published boolean NOT NULL DEFAULT false,
    PRIMARY KEY (tenant_id, id)
);

CREATE TABLE commerce.variant (
    tenant_id uuid NOT NULL,
    id uuid NOT NULL,
    product_id uuid NOT NULL,
    sku text NOT NULL CHECK (btrim(sku) <> ''),
    price_minor bigint NOT NULL CHECK (price_minor >= 0),
    currency text NOT NULL CHECK (currency = 'LKR'),
    attributes jsonb NOT NULL DEFAULT '{}' CHECK (jsonb_typeof(attributes) = 'object'),
    source_updated_at timestamptz NOT NULL,
    PRIMARY KEY (tenant_id, id),
    UNIQUE (tenant_id, sku),
    FOREIGN KEY (tenant_id, product_id) REFERENCES commerce.product(tenant_id, id)
);

CREATE TABLE commerce.inventory (
    tenant_id uuid NOT NULL,
    variant_id uuid NOT NULL,
    on_hand integer NOT NULL CHECK (on_hand >= 0),
    reserved integer NOT NULL DEFAULT 0 CHECK (reserved BETWEEN 0 AND on_hand),
    PRIMARY KEY (tenant_id, variant_id),
    FOREIGN KEY (tenant_id, variant_id) REFERENCES commerce.variant(tenant_id, id)
);

CREATE INDEX product_category_idx ON commerce.product (tenant_id, category) WHERE published;
CREATE INDEX variant_price_idx ON commerce.variant (tenant_id, price_minor, id);
CREATE INDEX variant_product_idx ON commerce.variant (tenant_id, product_id);

DO $$
DECLARE
    relation_name text;
BEGIN
    FOREACH relation_name IN ARRAY ARRAY['product', 'variant', 'inventory'] LOOP
        EXECUTE format('ALTER TABLE commerce.%I ENABLE ROW LEVEL SECURITY', relation_name);
        EXECUTE format(
            'CREATE POLICY merchant_read ON commerce.%I FOR SELECT TO commerce_catalog_reader
             USING (tenant_id = nullif(current_setting(''commerce.tenant_id'', true), '''')::uuid)',
            relation_name);
        EXECUTE format('GRANT SELECT ON commerce.%I TO commerce_catalog_reader', relation_name);
    END LOOP;
END $$;
