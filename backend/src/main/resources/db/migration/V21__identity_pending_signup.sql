-- Email verification at sign-up (M6 slice 2b, ADR 0017).
-- A sign-up is only a pending row until the emailed link is clicked; then the supplier and its
-- owner are created and the row is deleted. Only the SHA-256 hash of the link's token is stored.
-- Rows expire after 24 hours and are deleted by a background job.
CREATE TABLE identity.pending_signup (
    id            UUID         PRIMARY KEY,
    email         VARCHAR(254) NOT NULL CHECK (email = lower(email)),
    company_name  VARCHAR(100) NOT NULL,
    currency      VARCHAR(3)   NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    password_hash VARCHAR(255) NOT NULL,
    token_hash    VARCHAR(64)  NOT NULL CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    expires_at    TIMESTAMPTZ  NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL
);

-- The link is looked up by the hash of its token.
CREATE UNIQUE INDEX pending_signup_token_uk ON identity.pending_signup (token_hash);
-- A new sign-up replaces older ones for the same email.
CREATE INDEX pending_signup_email_ix ON identity.pending_signup (email);
-- The purge job deletes by expiry.
CREATE INDEX pending_signup_expires_ix ON identity.pending_signup (expires_at);

-- Sign-up limits share the counter table of login throttling (ADR 0016).
ALTER TABLE identity.login_attempt_window DROP CONSTRAINT login_attempt_window_key_kind_check;
ALTER TABLE identity.login_attempt_window ALTER COLUMN key_kind TYPE VARCHAR(12);
ALTER TABLE identity.login_attempt_window ADD CONSTRAINT login_attempt_window_key_kind_check
    CHECK (key_kind IN ('EMAIL', 'IP', 'SIGNUP_EMAIL', 'SIGNUP_IP'));
