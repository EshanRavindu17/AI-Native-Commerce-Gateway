CREATE ROLE commerce_cart_editor NOLOGIN;
GRANT USAGE ON SCHEMA commerce TO commerce_cart_editor;
CREATE TABLE commerce.cart (
    tenant_id uuid NOT NULL,
    id uuid NOT NULL DEFAULT gen_random_uuid(),
    issuer text NOT NULL,
    subject text NOT NULL,
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    PRIMARY KEY (tenant_id,id),
    UNIQUE (tenant_id,issuer,subject),
    FOREIGN KEY (tenant_id,issuer,subject) REFERENCES commerce.catalog_membership ON DELETE CASCADE
);
CREATE TABLE commerce.cart_item (
    tenant_id uuid NOT NULL,
    cart_id uuid NOT NULL,
    variant_id uuid NOT NULL,
    quantity integer NOT NULL CHECK (quantity BETWEEN 1 AND 999),
    PRIMARY KEY (tenant_id,cart_id,variant_id),
    FOREIGN KEY (tenant_id,cart_id) REFERENCES commerce.cart ON DELETE CASCADE,
    FOREIGN KEY (tenant_id,variant_id) REFERENCES commerce.variant
);
ALTER TABLE commerce.cart ENABLE ROW LEVEL SECURITY;
ALTER TABLE commerce.cart_item ENABLE ROW LEVEL SECURITY;
CREATE POLICY owned_cart ON commerce.cart TO commerce_cart_editor USING (
    tenant_id = nullif(current_setting('commerce.tenant_id',true),'')::uuid
    AND issuer = current_setting('commerce.issuer',true)
    AND subject = current_setting('commerce.subject',true)
);
CREATE POLICY owned_items ON commerce.cart_item TO commerce_cart_editor USING (
    EXISTS (SELECT FROM commerce.cart c WHERE c.id=cart_item.cart_id AND c.tenant_id=cart_item.tenant_id)
);
GRANT SELECT,INSERT,UPDATE(version) ON commerce.cart TO commerce_cart_editor;
GRANT SELECT,INSERT,UPDATE(quantity),DELETE ON commerce.cart_item TO commerce_cart_editor;
