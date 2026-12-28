-- Reports about suppliers and products (M9 slice 9h, ADR 0029). A buyer or their assistant writes one,
-- staff read it. A report never changes a listing on its own.
CREATE TABLE marketplace.report (
    id            UUID          PRIMARY KEY,
    listing_id    UUID          NOT NULL REFERENCES marketplace.listing (id),
    supplier_id   UUID          NOT NULL,
    -- Names as they were when it was reported.
    supplier_name VARCHAR(100)  NOT NULL,
    product_id    UUID,
    product_name  VARCHAR(255),
    buyer_id      UUID          NOT NULL,
    buyer_company VARCHAR(100)  NOT NULL,
    buyer_email   VARCHAR(254)  NOT NULL,
    reason        VARCHAR(20)   NOT NULL CHECK (reason IN
        ('WRONG_INFORMATION', 'FAKE_COMPANY', 'NOT_ALLOWED', 'OFFENSIVE', 'OTHER')),
    details       VARCHAR(1000),
    closed_at     TIMESTAMPTZ,
    created_at    TIMESTAMPTZ   NOT NULL,
    version       BIGINT        NOT NULL,
    CONSTRAINT report_product_ck CHECK ((product_id IS NULL) = (product_name IS NULL))
);
-- One open report per buyer and thing, so nobody fills the queue with copies.
CREATE UNIQUE INDEX report_open_uk ON marketplace.report
    (buyer_id, supplier_id, product_id) NULLS NOT DISTINCT WHERE closed_at IS NULL;
-- How many a buyer wrote in a day.
CREATE INDEX report_buyer_ix ON marketplace.report (buyer_id, created_at);
-- The staff's queue, oldest first, and what was closed, newest first.
CREATE INDEX report_open_ix ON marketplace.report (created_at, id) WHERE closed_at IS NULL;
CREATE INDEX report_closed_ix ON marketplace.report (closed_at DESC, id) WHERE closed_at IS NOT NULL;
CREATE INDEX report_listing_ix ON marketplace.report (listing_id);

-- Staff look a buyer up by company or email. pg_trgm: see V6.
CREATE INDEX buyer_search_trgm_ix ON identity.buyer
    USING gin (lower(company_name) gin_trgm_ops, email gin_trgm_ops);
CREATE INDEX buyer_created_ix ON identity.buyer (created_at DESC, id);
