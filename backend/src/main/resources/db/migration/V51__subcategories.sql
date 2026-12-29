-- Categories under other categories of the same supplier (M12, ADR 0039). Two levels: the application
-- refuses a third, with both rows locked.
ALTER TABLE catalog.category ADD COLUMN parent_id UUID;

ALTER TABLE catalog.category ADD CONSTRAINT category_parent_fk
    FOREIGN KEY (supplier_id, parent_id) REFERENCES catalog.category (supplier_id, id);
ALTER TABLE catalog.category ADD CONSTRAINT category_parent_other CHECK (parent_id <> id);

CREATE INDEX category_parent_ix ON catalog.category (supplier_id, parent_id)
    WHERE parent_id IS NOT NULL;
