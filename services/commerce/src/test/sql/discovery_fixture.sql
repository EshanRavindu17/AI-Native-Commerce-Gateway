-- Labeled browser-test data only.
INSERT INTO commerce.tenant VALUES ('00000000-0000-0000-0000-000000000003','Browser fixture');
INSERT INTO commerce.catalog_membership VALUES ('00000000-0000-0000-0000-000000000003','http://127.0.0.1:17891','fixture-shopper');
INSERT INTO commerce.discovery_grant SELECT tenant_id,issuer,subject,now()+interval '1 day'
  FROM commerce.catalog_membership WHERE subject='fixture-shopper';
INSERT INTO commerce.product
SELECT '00000000-0000-0000-0000-000000000003',md5('fixture-'||n)::uuid,'Fixture mechanical keyboard '||n,
       'keyboard','https://example.invalid/keyboard/'||n,true FROM generate_series(1,4) n;
INSERT INTO commerce.variant (tenant_id,id,product_id,sku,price_minor,currency,attributes,source_updated_at,valid_until)
SELECT tenant_id,id,id,'KEY-'||right(title,1),1600000 + right(title,1)::integer * 100000,'LKR',
       '{"switch":"tactile","use":"programming"}',now(),now()+interval '1 hour'
FROM commerce.product WHERE tenant_id='00000000-0000-0000-0000-000000000003';
INSERT INTO commerce.inventory SELECT tenant_id,id,1,0 FROM commerce.variant
WHERE tenant_id='00000000-0000-0000-0000-000000000003';
