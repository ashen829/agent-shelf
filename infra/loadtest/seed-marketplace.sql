-- Puts the 20 suppliers of seed.sql in the marketplace and adds 100 buyers, each with a connected
-- assistant. Run it with seed.sh, after seed.sql. It first removes the buyers and listings of an
-- earlier run (buyers at loadtest.invalid, suppliers whose slug starts with "loadtest-").
--
-- Access tokens are random and last a day. Only their SHA-256 hash is stored, as the app does. The
-- plaintext tokens are the only output (one per line). Nobody can log in as these buyers.

\set ON_ERROR_STOP on
SET client_min_messages = warning;

BEGIN;

DELETE FROM identity.buyer WHERE email LIKE '%@loadtest.invalid';
DELETE FROM marketplace.report
WHERE supplier_id IN (SELECT id FROM identity.supplier WHERE slug LIKE 'loadtest-%');
DELETE FROM marketplace.listing l
WHERE NOT EXISTS (SELECT 1 FROM identity.supplier s WHERE s.id = l.supplier_id)
   OR l.supplier_id IN (SELECT id FROM identity.supplier WHERE slug LIKE 'loadtest-%');

-- One in five hides its prices, one in seven its locations, so those checks are measured too.
INSERT INTO marketplace.listing (id, supplier_id, status, name, verified_name, verified_at, city,
                                 country, contact_email, verified_contact_email,
                                 prices_visible, stock_visible,
                                 locations_visible, visitors_allowed, visitors_see_prices, created_at, updated_at, version)
SELECT gen_random_uuid(), id, 'LISTED', name, name, now(), 'Colombo', 'LK',
       slug || '@loadtest.invalid', slug || '@loadtest.invalid', n % 5 <> 0, true, n % 7 <> 0, true, true, now(), now(), 0
FROM (SELECT s.*, row_number() OVER (ORDER BY slug) AS n
      FROM identity.supplier s WHERE slug LIKE 'loadtest-%') AS s;

-- Custom fields are private until a supplier shows them.
UPDATE catalog.category_field SET marketplace_visible = true
WHERE supplier_id IN (SELECT id FROM identity.supplier WHERE slug LIKE 'loadtest-%');

CREATE TEMP TABLE lt_buyer ON COMMIT DROP AS
SELECT gen_random_uuid() AS id, n,
       rtrim(translate(encode(
           decode(replace(gen_random_uuid()::text, '-', '')
                  || replace(gen_random_uuid()::text, '-', ''), 'hex'),
           'base64'), '+/', '-_'), '=') AS token
FROM generate_series(1, 100) AS n;
INSERT INTO identity.buyer (id, company_name, contact_name, country, email, password_hash, status,
                            created_at, updated_at, version)
SELECT id, 'Load Test Buyer ' || n, 'Load Test', 'LK', 'buyer-' || n || '@loadtest.invalid',
       'no password', 'ACTIVE', now(), now(), 0
FROM lt_buyer;

INSERT INTO connect.client (client_id, name, redirect_uris, fetched_at)
VALUES ('https://loadtest.invalid/client.json', 'Load test', '{https://loadtest.invalid/back}', now())
ON CONFLICT DO NOTHING;
INSERT INTO connect.connection (id, client_id, buyer_id, redirect_uri, code_challenge,
                                requested_scopes, scopes, code_used, access_hash, access_expires_at,
                                refresh_expires_at, created_at, connected_at)
SELECT gen_random_uuid(), 'https://loadtest.invalid/client.json', id,
       'https://loadtest.invalid/back', 'none', 'catalog.read', 'catalog.read', true,
       encode(sha256(convert_to(token, 'UTF8')), 'hex'), now() + interval '1 day',
       now() + interval '1 day', now(), now()
FROM lt_buyer;

ANALYZE catalog.category_field;
ANALYZE marketplace.listing;
ANALYZE identity.buyer;
ANALYZE connect.connection;

\pset tuples_only on
\pset format unaligned
SELECT token FROM lt_buyer ORDER BY n;

COMMIT;
