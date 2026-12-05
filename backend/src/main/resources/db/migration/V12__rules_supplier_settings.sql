-- Supplier-wide rules (M3 slice 2, ADR 0008): minimum order value, maximum discount, quote validity
-- and delivery areas. One row per supplier; `version` guards against two people saving at once.
CREATE TABLE rules.supplier_rules (
    id                   UUID          PRIMARY KEY,
    supplier_id          UUID          NOT NULL,
    currency             VARCHAR(3)    NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    -- NULL: no minimum.
    min_order_amount     NUMERIC(17, 4) CHECK (min_order_amount > 0),
    -- NULL: no limit. A percentage off the base price, at most 90.
    max_discount_percent NUMERIC(4, 2) CHECK (max_discount_percent > 0 AND max_discount_percent <= 90),
    quote_expiry_days    INT           NOT NULL DEFAULT 7 CHECK (quote_expiry_days BETWEEN 1 AND 90),
    created_at           TIMESTAMPTZ   NOT NULL,
    updated_at           TIMESTAMPTZ   NOT NULL,
    version              BIGINT        NOT NULL
);

CREATE UNIQUE INDEX supplier_rules_supplier_uk ON rules.supplier_rules (supplier_id);

-- Where the supplier delivers. No rows: anywhere. name_key is the name lower-cased with single
-- spaces, so "  colombo " matches "Colombo". No unique index on (supplier_rules_id, name_key):
-- replacing the list inserts the new rows before the old ones are deleted; the domain rules keep
-- names distinct.
CREATE TABLE rules.delivery_area (
    id                UUID        PRIMARY KEY,
    supplier_id       UUID        NOT NULL,
    supplier_rules_id UUID        NOT NULL REFERENCES rules.supplier_rules (id) ON DELETE CASCADE,
    name              VARCHAR(60) NOT NULL,
    name_key          VARCHAR(60) NOT NULL
);

CREATE INDEX delivery_area_rules_ix ON rules.delivery_area (supplier_rules_id);
CREATE INDEX delivery_area_supplier_key_ix ON rules.delivery_area (supplier_id, name_key);
