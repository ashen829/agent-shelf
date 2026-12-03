-- Reviewing AI suggestions (M2 slice 2). A suggestion becomes OUTDATED when approving it would no
-- longer fit: the product was edited or archived since, or the value breaks a product rule.
ALTER TABLE enrichment.product_suggestion DROP CONSTRAINT product_suggestion_status_check;
ALTER TABLE enrichment.product_suggestion ADD CONSTRAINT product_suggestion_status_check
    CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'OUTDATED'));

-- Filtering a job's suggestions by status, and walking pending ones in ID order (approve all).
CREATE INDEX product_suggestion_job_status_ix
    ON enrichment.product_suggestion (supplier_id, enrichment_job_id, status, id);
