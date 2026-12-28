-- Marketplace listings (M9 slice 9b, ADR 0027 and 0029): what a supplier shows to buyers it doesn't
-- know, and whether it is public.

-- Whether buyers in the marketplace see a custom field. Hidden until the supplier decides.
ALTER TABLE catalog.category_field ADD COLUMN marketplace_visible BOOLEAN NOT NULL DEFAULT FALSE;
CREATE INDEX category_field_supplier_ix ON catalog.category_field (supplier_id);

CREATE SCHEMA IF NOT EXISTS marketplace;

CREATE TABLE marketplace.listing (
    id                    UUID          PRIMARY KEY,
    supplier_id           UUID          NOT NULL,
    status                VARCHAR(10)   NOT NULL CHECK (status IN
        ('DRAFT', 'IN_REVIEW', 'LISTED', 'UNLISTED', 'SUSPENDED')),
    -- What the supplier wrote last. Staff check these three before buyers see them.
    name                  VARCHAR(100)  NOT NULL,
    website               VARCHAR(200),
    registration_number   VARCHAR(60),
    -- What staff checked last: buyers see these.
    verified_name         VARCHAR(100),
    verified_website      VARCHAR(200),
    verified_registration VARCHAR(60),
    verified_at           TIMESTAMPTZ,
    -- Public as soon as they are saved.
    summary               VARCHAR(1000),
    city                  VARCHAR(100),
    country               VARCHAR(2)    CHECK (country ~ '^[A-Z]{2}$'),
    contact_email         VARCHAR(254),
    prices_visible        BOOLEAN       NOT NULL,
    stock_visible         BOOLEAN       NOT NULL,
    locations_visible     BOOLEAN       NOT NULL,
    -- Set while something waits for staff: a first review, or changed company details.
    submitted_at          TIMESTAMPTZ,
    -- What staff told the supplier when they sent the listing back or suspended it.
    staff_message         VARCHAR(1000),
    created_at            TIMESTAMPTZ   NOT NULL,
    updated_at            TIMESTAMPTZ   NOT NULL,
    version               BIGINT        NOT NULL,
    -- Nothing is public without a check.
    CONSTRAINT listing_verified_ck CHECK (
        status NOT IN ('LISTED', 'UNLISTED') OR (verified_name IS NOT NULL AND verified_at IS NOT NULL)),
    CONSTRAINT listing_in_review_ck CHECK (status <> 'IN_REVIEW' OR submitted_at IS NOT NULL)
);

CREATE UNIQUE INDEX listing_supplier_uk ON marketplace.listing (supplier_id);
-- The suppliers buyers can search, and the staff's queue, longest wait first.
CREATE INDEX listing_status_ix ON marketplace.listing (status);
CREATE INDEX listing_submitted_ix ON marketplace.listing (submitted_at) WHERE submitted_at IS NOT NULL;
