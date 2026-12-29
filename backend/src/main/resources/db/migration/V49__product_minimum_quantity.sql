-- The smallest quantity of a product a supplier sells (M12, ADR 0037). NULL: no minimum.
ALTER TABLE catalog.product
    ADD COLUMN min_order_qty INT CHECK (min_order_qty BETWEEN 2 AND 10000000);

-- Imports can fill it.
ALTER TABLE catalog.import_job ADD COLUMN column_min_order_qty INT;
