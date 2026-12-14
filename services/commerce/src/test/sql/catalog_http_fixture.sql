-- Disposable integration database only, after V1 and V2.
INSERT INTO commerce.tenant VALUES
 ('00000000-0000-0000-0000-000000000001','HTTP A'),
 ('00000000-0000-0000-0000-000000000002','HTTP B');
INSERT INTO commerce.catalog_membership VALUES
 ('00000000-0000-0000-0000-000000000001','https://issuer.invalid','member'),
 ('00000000-0000-0000-0000-000000000001','https://issuer.invalid','other-member'),
 ('00000000-0000-0000-0000-000000000002','https://issuer.invalid','member');
INSERT INTO commerce.product
 SELECT id,id,'Fixture keyboard ' || right(name,1),'keyboard','https://example.invalid',true
 FROM commerce.tenant WHERE name IN ('HTTP A','HTTP B');
INSERT INTO commerce.variant (tenant_id,id,product_id,sku,price_minor,currency,source_updated_at,valid_until,attributes)
 SELECT tenant_id,id,id,'TEST',2000000,'LKR',now(),now()+interval '1 hour','{"switch":"tactile"}'::jsonb
 FROM commerce.product WHERE title LIKE 'Fixture keyboard %';
INSERT INTO commerce.inventory SELECT tenant_id,id,1,0 FROM commerce.variant WHERE sku='TEST';
