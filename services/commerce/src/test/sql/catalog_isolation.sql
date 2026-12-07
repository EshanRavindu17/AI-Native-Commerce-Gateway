-- Run with psql as migration owner against a migrated test database.
\set ON_ERROR_STOP on
BEGIN;
INSERT INTO commerce.tenant VALUES
    ('00000000-0000-0000-0000-000000000001', 'Fixture A'),
    ('00000000-0000-0000-0000-000000000002', 'Fixture B');
INSERT INTO commerce.product
    SELECT id, id, name, 'keyboard', 'https://example.invalid', true
    FROM commerce.tenant WHERE name IN ('Fixture A', 'Fixture B');
INSERT INTO commerce.variant (tenant_id,id,product_id,sku,price_minor,currency,source_updated_at)
    SELECT tenant_id,id,id,'SHARED-SKU',1999999,'LKR',now() FROM commerce.product
    WHERE title IN ('Fixture A', 'Fixture B');
INSERT INTO commerce.inventory
    SELECT tenant_id,id,1,0 FROM commerce.variant WHERE sku = 'SHARED-SKU';

SET LOCAL ROLE commerce_catalog_reader;
DO $$
DECLARE merchant uuid;
BEGIN
    IF EXISTS (SELECT FROM commerce.product) THEN
        RAISE EXCEPTION 'Missing context exposed catalog data';
    END IF;
    FOREACH merchant IN ARRAY ARRAY[
        '00000000-0000-0000-0000-000000000001'::uuid,
        '00000000-0000-0000-0000-000000000002'::uuid] LOOP
        PERFORM set_config('commerce.tenant_id', merchant::text, true);
        IF (SELECT count(*) FROM commerce.product) <> 1
            OR (SELECT count(*) FROM commerce.variant) <> 1
            OR (SELECT count(*) FROM commerce.inventory) <> 1
            OR NOT EXISTS (SELECT FROM commerce.variant WHERE tenant_id = merchant)
            OR has_table_privilege(current_user, 'commerce.inventory', 'UPDATE') THEN
            RAISE EXCEPTION 'Tenant isolation or read-only grant failed';
        END IF;
    END LOOP;
END $$;
ROLLBACK;
BEGIN;
SET LOCAL ROLE commerce_catalog_reader;
DO $$
BEGIN
    IF nullif(current_setting('commerce.tenant_id', true), '') IS NOT NULL THEN
        RAISE EXCEPTION 'Tenant context leaked into next transaction';
    END IF;
END $$;
ROLLBACK;
