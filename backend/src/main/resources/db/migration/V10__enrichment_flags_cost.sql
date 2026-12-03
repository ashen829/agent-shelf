-- M2 slice 3: flags (possible duplicates, odd prices) found at the end of an AI cleanup job, and
-- the cost of each job. Flags are only hints: they never change a product.
ALTER TABLE enrichment.enrichment_job
    ADD COLUMN flags_created INT NOT NULL DEFAULT 0 CHECK (flags_created >= 0),
    -- Dollars (not a product price, so not Money): up to six places, as jobs cost fractions of a cent.
    ADD COLUMN cost_amount   NUMERIC(14, 6) NOT NULL DEFAULT 0 CHECK (cost_amount >= 0),
    ADD COLUMN cost_currency VARCHAR(3) NOT NULL DEFAULT 'USD';

CREATE TABLE enrichment.product_flag (
    id                UUID         PRIMARY KEY,
    supplier_id       UUID         NOT NULL,
    enrichment_job_id UUID         NOT NULL
                        REFERENCES enrichment.enrichment_job (id) ON DELETE CASCADE,
    product_id        UUID         NOT NULL,
    -- For DUPLICATE: the product it looks like. NULL for ODD_PRICE.
    other_product_id  UUID,
    kind              VARCHAR(20)  NOT NULL CHECK (kind IN ('DUPLICATE', 'ODD_PRICE')),
    reason            VARCHAR(300) NOT NULL,
    status            VARCHAR(20)  NOT NULL CHECK (status IN ('OPEN', 'DISMISSED')),
    created_at        TIMESTAMPTZ  NOT NULL,
    updated_at        TIMESTAMPTZ  NOT NULL,
    version           BIGINT       NOT NULL,
    CHECK ((kind = 'DUPLICATE') = (other_product_id IS NOT NULL))
);

-- A job's flags by status and kind, in ID order (the review screen's filters).
CREATE INDEX product_flag_job_status_kind_ix
    ON enrichment.product_flag (supplier_id, enrichment_job_id, status, kind, id);
-- One flag per pair or product and kind in a job, so saving a job's flags twice can't double them.
CREATE UNIQUE INDEX product_flag_job_unique_ux ON enrichment.product_flag (
    enrichment_job_id, kind, product_id,
    coalesce(other_product_id, '00000000-0000-0000-0000-000000000000'::uuid));
