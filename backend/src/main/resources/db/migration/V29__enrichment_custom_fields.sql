-- AI suggestions for empty custom fields (M7 slice 7g). attribute_key and attribute_label say which
-- field a suggestion fills; the label is kept as it was, so old suggestions stay readable after the
-- supplier renames or removes the field.
ALTER TABLE enrichment.product_suggestion
    ADD COLUMN attribute_key   VARCHAR(40),
    ADD COLUMN attribute_label VARCHAR(140);

ALTER TABLE enrichment.product_suggestion DROP CONSTRAINT product_suggestion_field_check;
ALTER TABLE enrichment.product_suggestion ADD CONSTRAINT product_suggestion_field_check
    CHECK (field IN ('NAME', 'CATEGORY', 'UNIT', 'DESCRIPTION', 'ATTRIBUTE'));
ALTER TABLE enrichment.product_suggestion ADD CONSTRAINT product_suggestion_attribute_check
    CHECK ((field = 'ATTRIBUTE') = (attribute_key IS NOT NULL)
       AND (attribute_key IS NULL) = (attribute_label IS NULL));

-- One suggestion per product field, and one per custom field.
ALTER TABLE enrichment.product_suggestion
    DROP CONSTRAINT product_suggestion_enrichment_job_id_product_id_field_key;
CREATE UNIQUE INDEX product_suggestion_one_per_field_uk
    ON enrichment.product_suggestion (enrichment_job_id, product_id, field, attribute_key)
    NULLS NOT DISTINCT;
