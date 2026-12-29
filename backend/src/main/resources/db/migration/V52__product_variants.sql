-- Products of one supplier and category with the same variant group are variants of each other
-- (M12, ADR 0040). The key is worked out here, so every query can compare one value.
ALTER TABLE catalog.product
    ADD COLUMN variant_group TEXT CHECK (length(variant_group) BETWEEN 1 AND 100),
    ADD COLUMN variant_key UUID GENERATED ALWAYS AS (
        CASE WHEN variant_group IS NOT NULL THEN
            cast(md5(cast(supplier_id AS text) || coalesce(cast(category_id AS text), '-')
                || lower(variant_group)) AS uuid)
        END
    ) STORED;

CREATE INDEX product_variant_ix ON catalog.product (supplier_id, variant_key)
    WHERE variant_key IS NOT NULL;

-- Imports can fill it.
ALTER TABLE catalog.import_job ADD COLUMN column_variant_group INT;
