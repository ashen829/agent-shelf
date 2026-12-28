-- Searching every listed supplier at once (M9 slice 9f, ADR 0027).

-- The words strangers may search. search_text also holds private custom field values, which would
-- otherwise be guessable from which products match.
ALTER TABLE catalog.product
    ADD COLUMN public_text TEXT GENERATED ALWAYS AS (
        lower(sku) || ' ' || lower(name) || ' ' || coalesce(lower(category), '')
    ) STORED;
CREATE INDEX product_public_trgm_ix ON catalog.product USING gin (public_text gin_trgm_ops);

-- A category name is matched across suppliers first, then its products by category ID.
CREATE INDEX category_name_ix ON catalog.category (lower(name));
CREATE INDEX product_category_active_ix ON catalog.product (category_id) WHERE status = 'ACTIVE';

-- A buyer's assistant isn't bound to one supplier: its calls are counted per buyer.
ALTER TABLE agentgateway.agent_rate_window ALTER COLUMN supplier_id DROP NOT NULL;
