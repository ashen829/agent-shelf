-- The public storefront (M12, ADR 0035). Suppliers decide whether visitors see prices, and whether a
-- product is in stock: off until they say so.
ALTER TABLE marketplace.listing ADD COLUMN visitors_see_prices BOOLEAN NOT NULL DEFAULT false;

-- Each supplier's newest products.
CREATE INDEX product_supplier_newest_ix ON catalog.product (supplier_id, created_at DESC, id)
    WHERE status = 'ACTIVE';

-- Each supplier's latest photos, for pictures of categories and the home page.
CREATE INDEX media_item_supplier_photos_ix ON media.media_item (supplier_id, created_at DESC, id)
    WHERE kind = 'PHOTO' AND status = 'READY';
