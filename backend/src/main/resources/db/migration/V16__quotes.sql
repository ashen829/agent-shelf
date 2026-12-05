-- Quotes (M5 slice 1, ADR 0012): an AI buying agent asks a supplier for a price on an order. Every
-- quote starts PENDING and needs the supplier's approval; nothing here takes payment or accepts an
-- order. Prices and product details are copied at request time, so a quote keeps showing what the
-- agent was told even if the supplier changes the catalog later.
CREATE SCHEMA IF NOT EXISTS quotes;

CREATE TABLE quotes.quote (
    id                  UUID          PRIMARY KEY,
    supplier_id         UUID          NOT NULL,
    buyer_agent_id      UUID          NOT NULL,
    agent_name          VARCHAR(60)   NOT NULL,
    buyer_ref           VARCHAR(64)   NOT NULL,
    status              VARCHAR(10)   NOT NULL
                        CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'EXPIRED')),
    delivery_area       VARCHAR(100),
    notes               VARCHAR(1000),
    subtotal_amount     NUMERIC(17,4) NOT NULL CHECK (subtotal_amount >= 0),
    subtotal_currency   VARCHAR(3)    NOT NULL,
    item_count          INTEGER       NOT NULL CHECK (item_count BETWEEN 1 AND 50),
    request_fingerprint VARCHAR(64)   NOT NULL CHECK (request_fingerprint ~ '^[0-9a-f]{64}$'),
    expires_at          TIMESTAMPTZ   NOT NULL,
    created_at          TIMESTAMPTZ   NOT NULL,
    updated_at          TIMESTAMPTZ   NOT NULL,
    version             BIGINT        NOT NULL
);

-- One quote per agent and buyerRef: an agent that retries gets the quote it already made.
CREATE UNIQUE INDEX quote_agent_buyer_ref_uk ON quotes.quote (buyer_agent_id, buyer_ref);
-- The inbox: a supplier's quotes by status, newest first, and all of them.
CREATE INDEX quote_supplier_status_created_ix ON quotes.quote (supplier_id, status, created_at DESC);
CREATE INDEX quote_supplier_created_ix ON quotes.quote (supplier_id, created_at DESC);

CREATE TABLE quotes.quote_item (
    id                     UUID          PRIMARY KEY,
    quote_id               UUID          NOT NULL REFERENCES quotes.quote (id),
    supplier_id            UUID          NOT NULL,
    position               INTEGER       NOT NULL,
    product_id             UUID          NOT NULL,
    sku                    VARCHAR(64)   NOT NULL,
    name                   VARCHAR(255)  NOT NULL,
    quantity               INTEGER       NOT NULL CHECK (quantity >= 1),
    unit_price_amount      NUMERIC(17,4) NOT NULL CHECK (unit_price_amount >= 0),
    line_total_amount      NUMERIC(19,4) NOT NULL CHECK (line_total_amount >= 0),
    tier_min_quantity      INTEGER,
    limited_by_max_discount BOOLEAN      NOT NULL,
    stock_at_request       INTEGER       NOT NULL CHECK (stock_at_request >= 0)
);

CREATE INDEX quote_item_quote_ix ON quotes.quote_item (quote_id, position);
