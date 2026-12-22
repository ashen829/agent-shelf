-- catalog module: custom field values on products (ADR 0020, slice 7b).
--
-- Values live in one JSONB object per product, keyed by field key. The server checks every value
-- against the category's template before it is stored; the database only checks the shape.

ALTER TABLE catalog.product
    ADD COLUMN attributes JSONB NOT NULL DEFAULT '{}'::jsonb
        CONSTRAINT product_attributes_object CHECK (jsonb_typeof(attributes) = 'object');

-- Exact-match filters (yes/no, choices, numbers) use @> on this index.
CREATE INDEX product_attributes_gin_ix ON catalog.product USING gin (attributes jsonb_path_ops);

-- The words a search finds in custom fields: every string value of at most 500 characters (text,
-- choices, dates) and every string in a list (several choices), lower-cased. Long descriptions stay
-- out so the search index stays small. Depends only on its argument, so it is IMMUTABLE and can
-- feed a generated column, which keeps the search text in step with every change, bulk ones too.
CREATE FUNCTION catalog.attribute_search_text(attrs jsonb)
    RETURNS text
    LANGUAGE sql
    IMMUTABLE
    PARALLEL SAFE
    RETURN (
        SELECT coalesce(pg_catalog.string_agg(pg_catalog.lower(v.text), ' ' ORDER BY v.ord), '')
        FROM (
            SELECT item OPERATOR(pg_catalog.#>>) '{}'::text[] AS text, ord
            FROM pg_catalog.jsonb_path_query(attrs, 'lax $.*[*]') WITH ORDINALITY AS q(item, ord)
            WHERE pg_catalog.jsonb_typeof(item) = 'string'
        ) v
        WHERE pg_catalog.length(v.text) <= 500
    );

-- The search text gains the custom field words. A generated column can't be altered, so it is
-- dropped (with its trigram index) and added again with the longer expression.
DROP INDEX catalog.product_search_trgm_ix;
ALTER TABLE catalog.product DROP COLUMN search_text;
ALTER TABLE catalog.product
    ADD COLUMN search_text TEXT GENERATED ALWAYS AS (
        lower(sku) || ' ' || lower(name) || ' ' || coalesce(lower(category), '')
            || ' ' || catalog.attribute_search_text(attributes)
    ) STORED;
CREATE INDEX product_search_trgm_ix ON catalog.product USING gin (search_text gin_trgm_ops);
