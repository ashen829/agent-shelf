-- Finding products with nearly the same name (possible duplicates, M2). pg_trgm is already
-- installed (V6). The index serves `lower(name) % lower(name)` and similarity() lookups.
CREATE INDEX product_name_trgm_ix ON catalog.product USING gin (lower(name) gin_trgm_ops);
