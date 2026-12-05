-- Quantity price tiers (M3 slice 1, ADR 0007). The rules module owns this schema. Products live in
-- the catalog module and are referenced by ID only (no cross-module foreign keys).
CREATE SCHEMA IF NOT EXISTS rules;

-- One row per product that has quantity prices. `version` makes edits safe when two people save at
-- the same time. The tiers are rows of price_tier. A schedule with no tiers is allowed (a supplier
-- who removed all quantity prices keeps the row, so version numbers never go back).
CREATE TABLE rules.tier_schedule (
    id          UUID        PRIMARY KEY,
    supplier_id UUID        NOT NULL,
    product_id  UUID        NOT NULL,
    currency    VARCHAR(3)  NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    created_at  TIMESTAMPTZ NOT NULL,
    updated_at  TIMESTAMPTZ NOT NULL,
    version     BIGINT      NOT NULL
);

-- A supplier's schedule for a product, and the lookup for "which of these products have tiers".
CREATE UNIQUE INDEX tier_schedule_supplier_product_uk ON rules.tier_schedule (supplier_id, product_id);

-- "From min_quantity units, each costs unit_price". Same four decimal places as product prices.
-- No unique index on (tier_schedule_id, min_quantity): replacing a schedule inserts the new rows
-- before the old ones are deleted. The domain rules guarantee distinct quantities.
CREATE TABLE rules.price_tier (
    id               UUID          PRIMARY KEY,
    supplier_id      UUID          NOT NULL,
    tier_schedule_id UUID          NOT NULL REFERENCES rules.tier_schedule (id) ON DELETE CASCADE,
    min_quantity     INT           NOT NULL CHECK (min_quantity >= 2),
    unit_price       NUMERIC(17, 4) NOT NULL CHECK (unit_price > 0)
);

CREATE INDEX price_tier_schedule_ix ON rules.price_tier (tier_schedule_id, min_quantity);
