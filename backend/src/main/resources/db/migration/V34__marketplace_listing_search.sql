-- Staff look a supplier up by its written or checked name (M9 slice 9c). pg_trgm: see V6.
CREATE INDEX listing_name_trgm_ix ON marketplace.listing
    USING gin (lower(name) gin_trgm_ops, lower(verified_name) gin_trgm_ops);
