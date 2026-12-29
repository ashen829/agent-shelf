-- Load test data: 20 suppliers with 100,000 messy products in all (two with 23,000, the others with
-- 3,000), custom field values on all that have a category,
-- a third of them in groups of up to 6 variants, a third of the categories under another one, a location on four in ten, quantity
-- prices on some, order rules, and 5 agent keys per supplier (100 keys). Run it with seed.sh, never by hand against a
-- real database: it first removes the data of an earlier run (suppliers whose slug starts with
-- "loadtest-") and leaves every other row alone.
--
-- Keys are random. Only their SHA-256 hash is stored, as the app does. The plaintext keys are the
-- only output of this script (one per line), so seed.sh can write them to keys.txt for k6.

\set ON_ERROR_STOP on
SET client_min_messages = warning;

BEGIN;

-- Remove an earlier run.
CREATE TEMP TABLE old_supplier ON COMMIT DROP AS
    SELECT id FROM identity.supplier WHERE slug LIKE 'loadtest-%';
DELETE FROM insights.agent_event WHERE supplier_id IN (SELECT id FROM old_supplier);
DELETE FROM agentgateway.agent_rate_window WHERE supplier_id IN (SELECT id FROM old_supplier);
DELETE FROM agentgateway.buyer_agent WHERE supplier_id IN (SELECT id FROM old_supplier);
DELETE FROM rules.tier_schedule WHERE supplier_id IN (SELECT id FROM old_supplier);
DELETE FROM rules.supplier_rules WHERE supplier_id IN (SELECT id FROM old_supplier);
DELETE FROM catalog.product WHERE supplier_id IN (SELECT id FROM old_supplier);
DELETE FROM catalog.category WHERE supplier_id IN (SELECT id FROM old_supplier);
DELETE FROM identity.supplier WHERE id IN (SELECT id FROM old_supplier);

-- Suppliers.
CREATE TEMP TABLE lt_supplier ON COMMIT DROP AS
    SELECT gen_random_uuid() AS id, n
    FROM generate_series(1, 20) AS n;
INSERT INTO identity.supplier (id, name, slug, currency, created_at, updated_at, version)
SELECT id, 'Load Test Wholesale ' || n, 'loadtest-' || lpad(n::text, 2, '0'), 'USD', now(), now(), 0
FROM lt_supplier;

-- Products: names built from a hardware vocabulary, written the messy way real price lists are
-- (case, spacing and unit spelling vary). search.js draws its queries from the same words.
CREATE TEMP TABLE lt_word ON COMMIT DROP AS
SELECT
    ARRAY['PVC', 'Copper', 'Brass', 'Steel', 'Galvanized', 'Stainless', 'Plastic', 'Aluminium',
          'Rubber', 'Nylon'] AS material,
    ARRAY['Pipe', 'Elbow', 'Tee', 'Coupling', 'Valve', 'Hose', 'Clamp', 'Bolt', 'Screw', 'Nut',
          'Washer', 'Bracket', 'Hinge', 'Cable', 'Tape', 'Sealant', 'Adapter', 'Flange', 'Cap',
          'Union'] AS item,
    ARRAY['10mm', '15mm', '20mm', '25mm', '32mm', '1/2"', '3/4"', '1"', 'M6', 'M8', 'M10',
          '50m', '100m', '2.5mm2'] AS size,
    ARRAY['Plumbing', 'Fasteners', 'Electrical', 'Hardware', 'Fittings', 'Sealants', 'Hoses',
          'Valves', 'Brackets', 'Tools', 'Cables', 'Pipes', 'Adhesives', 'Safety',
          'Garden'] AS category,
    ARRAY['pcs', 'box', 'roll', 'm', 'kg', 'pack'] AS unit;

-- Every category has the same six fields, so any filter in lib.js fits any category.
INSERT INTO catalog.category (id, supplier_id, name, created_at, updated_at, version)
SELECT gen_random_uuid(), s.id, c.name, now(), now(), 0
FROM lt_supplier s
CROSS JOIN (SELECT unnest(category) AS name FROM lt_word) AS c;
UPDATE catalog.category c SET parent_id = top.id
FROM catalog.category top
JOIN lt_supplier s ON s.id = top.supplier_id
WHERE c.supplier_id = top.supplier_id
  AND (top.name, c.name) IN (('Hardware', 'Fasteners'), ('Hardware', 'Brackets'), ('Hardware', 'Tools'),
                             ('Plumbing', 'Pipes'), ('Plumbing', 'Valves'));
INSERT INTO catalog.category_field (id, supplier_id, category_id, field_key, label, field_type,
                                    unit, required, position, choices)
SELECT gen_random_uuid(), c.supplier_id, c.id, f.key, f.label, f.type, f.unit, false, f.position,
       CASE WHEN f.key = 'material' THEN (SELECT to_jsonb(material) FROM lt_word) END
FROM catalog.category c
JOIN lt_supplier s ON s.id = c.supplier_id
CROSS JOIN (VALUES ('material', 'Material', 'CHOICE', NULL, 0),
                   ('size', 'Size', 'TEXT', NULL, 1),
                   ('grade', 'Grade', 'NUMBER', NULL, 2),
                   ('weight', 'Weight', 'NUMBER', 'kg', 3),
                   ('certified', 'Certified', 'YES_NO', NULL, 4),
                   ('made_on', 'Made on', 'DATE', NULL, 5)) AS f (key, label, type, unit, position);

INSERT INTO catalog.product (id, supplier_id, sku, name, description, category, category_id, unit,
                             price_amount, price_currency, stock_qty, status, attributes,
                             location_name, latitude, longitude, variant_group,
                             created_at, updated_at, version)
SELECT gen_random_uuid(),
       s.id,
       upper(left(p.material, 3)) || '-' || upper(left(p.item, 3)) || '-' || lpad(i::text, 5, '0'),
       CASE i % 4
           WHEN 0 THEN p.material || ' ' || p.item || ' ' || p.size
           WHEN 1 THEN lower(p.material || ' ' || p.item) || '  ' || upper(p.size)
           WHEN 2 THEN upper(p.item) || ', ' || p.material || ' (' || p.size || ')'
           ELSE p.material || '-' || p.item || ' ' || replace(p.size, 'mm', ' mm')
       END,
       CASE WHEN i % 3 = 0 THEN NULL ELSE 'Grade ' || (i % 5 + 1) || ' ' || lower(p.item) END,
       c.name,
       c.id,
       p.unit,
       round((0.05 + random() * 250)::numeric, 4),
       'USD',
       CASE WHEN i % 10 = 0 THEN 0 ELSE (random() * 5000)::int END,
       CASE WHEN i % 50 = 0 THEN 'ARCHIVED' ELSE 'ACTIVE' END,
       CASE WHEN c.id IS NULL THEN '{}'::jsonb ELSE jsonb_build_object(
           'material', p.material,
           'size', p.size,
           'grade', i % 5 + 1,
           'weight', round((random() * 40)::numeric, 2),
           'certified', i % 4 = 0,
           'made_on', to_char(date '2024-01-01' + i % 700, 'YYYY-MM-DD')) END,
       place.name,
       round((place.latitude + (random() - 0.5) * 0.4)::numeric, 6),
       round((place.longitude + (random() - 0.5) * 0.4)::numeric, 6),
       -- Every 60th product has the same material, item and category, in another size.
       CASE WHEN i % 3 = 0 THEN i % 60 || '-' || i / 360 END,
       now(), now(), 0
FROM lt_supplier s
CROSS JOIN LATERAL generate_series(1, CASE WHEN s.n <= 2 THEN 23000 ELSE 3000 END) AS i
CROSS JOIN LATERAL (
    SELECT w.material[1 + (i * 7 + s.n) % 10] AS material,
           w.item[1 + (i * 3 + s.n) % 20] AS item,
           w.size[1 + (i * 11) % 14] AS size,
           w.category[1 + (i * 5 + s.n) % 15] AS category,
           w.unit[1 + i % 6] AS unit
    FROM lt_word w
) AS p
LEFT JOIN catalog.category c
       ON c.supplier_id = s.id AND c.name = p.category AND i % 25 <> 0
-- Four in ten products are in or around one of four cities (the same as in lib.js).
LEFT JOIN (VALUES (0, 'Colombo', 6.9271, 79.8612), (1, 'Kandy', 7.2906, 80.6337),
                  (2, 'Galle', 6.0329, 80.2168), (3, 'Jaffna', 9.6615, 80.0255))
       AS place (slot, name, latitude, longitude) ON place.slot = i % 10;

-- Quantity prices on every third product: 5% off from 10, 10% off from 100.
CREATE TEMP TABLE lt_schedule ON COMMIT DROP AS
    SELECT gen_random_uuid() AS id, p.supplier_id, p.id AS product_id, p.price_amount
    FROM catalog.product p
    JOIN lt_supplier s ON s.id = p.supplier_id
    WHERE abs(hashtext(p.id::text)) % 3 = 0 AND p.price_amount >= 1;
INSERT INTO rules.tier_schedule (id, supplier_id, product_id, currency, created_at, updated_at, version)
SELECT id, supplier_id, product_id, 'USD', now(), now(), 0 FROM lt_schedule;
INSERT INTO rules.price_tier (id, supplier_id, tier_schedule_id, min_quantity, unit_price)
SELECT gen_random_uuid(), supplier_id, id, t.qty, round(price_amount * t.factor, 4)
FROM lt_schedule
CROSS JOIN (VALUES (10, 0.95), (100, 0.90)) AS t (qty, factor);

-- Order rules: at most 8% off, so some quantity prices get capped.
INSERT INTO rules.supplier_rules (id, supplier_id, currency, min_order_amount, max_discount_percent,
                                  quote_expiry_days, created_at, updated_at, version)
SELECT gen_random_uuid(), id, 'USD', 50, 8, 7, now(), now(), 0 FROM lt_supplier;

-- Agent keys: "ash_" and 32 random bytes in URL-safe Base64, the shape the app checks.
CREATE TEMP TABLE lt_key ON COMMIT DROP AS
    SELECT s.id AS supplier_id, k,
           'ash_' || rtrim(translate(encode(
               decode(replace(gen_random_uuid()::text, '-', '')
                      || replace(gen_random_uuid()::text, '-', ''), 'hex'),
               'base64'), '+/', '-_'), '=') AS key
    FROM lt_supplier s
    CROSS JOIN generate_series(1, 5) AS k;
INSERT INTO agentgateway.buyer_agent (id, supplier_id, name, key_prefix, key_hash, status,
                                      created_at, updated_at, version)
SELECT gen_random_uuid(), supplier_id, 'Load test agent ' || k, left(key, 8),
       encode(sha256(convert_to(key, 'UTF8')), 'hex'), 'ACTIVE', now(), now(), 0
FROM lt_key;

ANALYZE catalog.category;
ANALYZE catalog.product;
ANALYZE rules.tier_schedule;
ANALYZE rules.price_tier;

\pset tuples_only on
\pset format unaligned
SELECT key FROM lt_key ORDER BY supplier_id, k;

COMMIT;
