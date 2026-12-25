-- Video links next to product photos (ADR 0021, slice 7d.2). A video is only a link to YouTube or
-- Vimeo: nothing is stored or fetched, so it has no files, size or checksum.

ALTER TABLE media.media_item DROP CONSTRAINT media_item_kind_check;
ALTER TABLE media.media_item ADD CONSTRAINT media_item_kind_check CHECK (kind IN ('PHOTO', 'VIDEO'));

ALTER TABLE media.media_item ALTER COLUMN content_type DROP NOT NULL;
ALTER TABLE media.media_item ALTER COLUMN sha256 DROP NOT NULL;
ALTER TABLE media.media_item ADD COLUMN video_provider VARCHAR(20)
    CHECK (video_provider IN ('YOUTUBE', 'VIMEO'));
-- YouTube: 11 characters. Vimeo: the number, and for unlisted videos "/" and a hash.
ALTER TABLE media.media_item ADD COLUMN video_id VARCHAR(40)
    CHECK (video_id ~ '^[A-Za-z0-9_/-]{1,40}$');

-- A photo has its file details; a video has its link and nothing stored.
ALTER TABLE media.media_item ADD CONSTRAINT media_item_kind_fields_check CHECK (
    (kind = 'PHOTO' AND content_type IS NOT NULL AND sha256 IS NOT NULL
        AND video_provider IS NULL AND video_id IS NULL)
    OR (kind = 'VIDEO' AND video_provider IS NOT NULL AND video_id IS NOT NULL
        AND content_type IS NULL AND sha256 IS NULL AND original_key IS NULL
        AND large_key IS NULL AND thumbnail_key IS NULL AND stored_bytes = 0));
