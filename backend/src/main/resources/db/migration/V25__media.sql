-- media module: product photos (ADR 0021).
--
-- Files live in S3-compatible storage; this table holds what is known about each one. Products are
-- referenced by ID only (no foreign key across modules).

CREATE SCHEMA IF NOT EXISTS media;

CREATE TABLE media.media_item (
    id               UUID         PRIMARY KEY,
    supplier_id      UUID         NOT NULL,
    product_id       UUID         NOT NULL,
    kind             VARCHAR(20)  NOT NULL CHECK (kind IN ('PHOTO')),
    -- UPLOADED: the original is stored and waits for processing. READY: shown to buyers.
    -- REJECTED: not an image we accept (reason says why). DELETED: removed by the supplier; the
    -- clean-up job deletes its files, then the row.
    status           VARCHAR(20)  NOT NULL CHECK (status IN ('UPLOADED', 'READY', 'REJECTED', 'DELETED')),
    rejection_reason VARCHAR(200),
    content_type     VARCHAR(50)  NOT NULL,
    original_key     VARCHAR(200),
    large_key        VARCHAR(200),
    thumbnail_key    VARCHAR(200),
    original_bytes   BIGINT       NOT NULL CHECK (original_bytes >= 0),
    -- Everything this photo takes in storage: original, large and thumbnail. Counts toward the quota.
    stored_bytes     BIGINT       NOT NULL CHECK (stored_bytes >= 0),
    width            INTEGER      CHECK (width > 0),
    height           INTEGER      CHECK (height > 0),
    sha256           VARCHAR(64)  NOT NULL CHECK (sha256 ~ '^[0-9a-f]{64}$'),
    alt_text         VARCHAR(250),
    position         INTEGER      NOT NULL CHECK (position >= 0),
    created_at       TIMESTAMPTZ  NOT NULL,
    updated_at       TIMESTAMPTZ  NOT NULL,
    version          BIGINT       NOT NULL
);

-- A product's photos in order, without the deleted ones.
CREATE INDEX media_item_product_ix ON media.media_item (supplier_id, product_id, position)
    WHERE status <> 'DELETED';
-- Storage used per supplier (the quota).
CREATE INDEX media_item_supplier_ix ON media.media_item (supplier_id);
-- The clean-up job: deleted, rejected and stuck items by age.
CREATE INDEX media_item_status_updated_ix ON media.media_item (status, updated_at);

-- Uploads per supplier per minute, counted in PostgreSQL so the limit holds across instances.
CREATE TABLE media.upload_window (
    supplier_id  UUID        NOT NULL,
    window_start TIMESTAMPTZ NOT NULL,
    uploads      INTEGER     NOT NULL CHECK (uploads >= 0),
    PRIMARY KEY (supplier_id, window_start)
);
