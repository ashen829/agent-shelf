-- A supplier's logo for the marketplace (ADR 0027, slice 9b.2): stored and processed like a product
-- photo, but it belongs to no product.
ALTER TABLE media.media_item DROP CONSTRAINT media_item_kind_check;
ALTER TABLE media.media_item ADD CONSTRAINT media_item_kind_check
    CHECK (kind IN ('PHOTO', 'VIDEO', 'LOGO'));

ALTER TABLE media.media_item ALTER COLUMN product_id DROP NOT NULL;
ALTER TABLE media.media_item ADD CONSTRAINT media_item_product_check
    CHECK ((kind = 'LOGO') = (product_id IS NULL));

ALTER TABLE media.media_item DROP CONSTRAINT media_item_kind_fields_check;
ALTER TABLE media.media_item ADD CONSTRAINT media_item_kind_fields_check CHECK (
    (kind IN ('PHOTO', 'LOGO') AND content_type IS NOT NULL AND sha256 IS NOT NULL
        AND video_provider IS NULL AND video_id IS NULL)
    OR (kind = 'VIDEO' AND video_provider IS NOT NULL AND video_id IS NOT NULL
        AND content_type IS NULL AND sha256 IS NULL AND original_key IS NULL
        AND large_key IS NULL AND thumbnail_key IS NULL AND stored_bytes = 0));

-- A supplier's logos, newest first: the one shown and at most one being processed.
CREATE INDEX media_item_logo_ix ON media.media_item (supplier_id, created_at DESC)
    WHERE kind = 'LOGO' AND status <> 'DELETED';
