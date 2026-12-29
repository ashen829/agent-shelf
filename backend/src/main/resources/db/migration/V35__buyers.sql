-- Buyers who use the marketplace (M9 slice 9d, ADR 0028). They belong to no supplier, and one email
-- may have both a buyer and a supplier account.
CREATE TABLE identity.buyer (
    id            UUID         PRIMARY KEY,
    company_name  VARCHAR(100) NOT NULL,
    contact_name  VARCHAR(100) NOT NULL,
    country       VARCHAR(2)   NOT NULL CHECK (country ~ '^[A-Z]{2}$'),
    email         VARCHAR(254) NOT NULL CHECK (email = lower(email)),
    password_hash VARCHAR(255) NOT NULL,
    status        VARCHAR(10)  NOT NULL CHECK (status IN ('ACTIVE', 'SUSPENDED')),
    created_at    TIMESTAMPTZ  NOT NULL,
    updated_at    TIMESTAMPTZ  NOT NULL,
    version       BIGINT       NOT NULL,
    CONSTRAINT buyer_email_uk UNIQUE (email)
);

-- As with suppliers (V21), an account exists only once the emailed link was opened. A new sign-up
-- replaces the older one for the same address.
CREATE TABLE identity.pending_buyer (
    email         VARCHAR(254) PRIMARY KEY CHECK (email = lower(email)),
    company_name  VARCHAR(100) NOT NULL,
    contact_name  VARCHAR(100) NOT NULL,
    country       VARCHAR(2)   NOT NULL CHECK (country ~ '^[A-Z]{2}$'),
    password_hash VARCHAR(255) NOT NULL,
    token_hash    VARCHAR(64)  NOT NULL CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    expires_at    TIMESTAMPTZ  NOT NULL
);
CREATE UNIQUE INDEX pending_buyer_token_uk ON identity.pending_buyer (token_hash);
CREATE INDEX pending_buyer_expires_ix ON identity.pending_buyer (expires_at);
