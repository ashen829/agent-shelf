-- catalog module: importing custom field values (ADR 0024).

-- One category for every row of the file, when the supplier chose one instead of a category column.
-- The composite key makes the database refuse another supplier's category.
ALTER TABLE catalog.import_job ADD COLUMN target_category_id UUID;
ALTER TABLE catalog.import_job ADD CONSTRAINT import_job_target_category_fk
    FOREIGN KEY (supplier_id, target_category_id) REFERENCES catalog.category (supplier_id, id);

-- Which file column fills which field key: [{"column": 4, "key": "year"}, ...].
ALTER TABLE catalog.import_job
    ADD COLUMN field_columns JSONB NOT NULL DEFAULT '[]'::jsonb
        CONSTRAINT import_job_field_columns_array CHECK (jsonb_typeof(field_columns) = 'array');

-- Values left out because the row's category has no such field (category column imports).
ALTER TABLE catalog.import_job ADD COLUMN values_skipped INTEGER NOT NULL DEFAULT 0
    CHECK (values_skipped >= 0);
