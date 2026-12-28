-- Passwords are chosen after the emailed link, and can be reset (M9 slice 9j, ADR 0030).

-- A waiting sign-up no longer has a password. The columns stay for one release, so the version before
-- this one still runs against this schema.
ALTER TABLE identity.pending_signup ALTER COLUMN password_hash DROP NOT NULL;
ALTER TABLE identity.pending_buyer ALTER COLUMN password_hash DROP NOT NULL;
UPDATE identity.pending_signup SET password_hash = NULL;
UPDATE identity.pending_buyer SET password_hash = NULL;

-- One waiting reset per account. Only the SHA-256 hash of the link's token is stored.
CREATE TABLE identity.password_reset (
    account_kind VARCHAR(10)  NOT NULL CHECK (account_kind IN ('SUPPLIER', 'BUYER')),
    account_id   UUID         NOT NULL,
    token_hash   VARCHAR(64)  NOT NULL CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    expires_at   TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (account_kind, account_id)
);
CREATE UNIQUE INDEX password_reset_token_uk ON identity.password_reset (token_hash);
CREATE INDEX password_reset_expires_ix ON identity.password_reset (expires_at);
