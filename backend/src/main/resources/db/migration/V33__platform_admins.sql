-- Platform admins and what they did (M9 slice 9c, ADR 0029). They are accounts of their own, not a
-- role of a supplier's user.
CREATE TABLE identity.platform_admin (
    id                UUID         PRIMARY KEY,
    email             VARCHAR(254) NOT NULL CHECK (email = lower(email)),
    status            VARCHAR(10)  NOT NULL CHECK (status IN ('INVITED', 'ACTIVE', 'DISABLED')),
    password_hash     VARCHAR(255),
    -- Only the SHA-256 hash of the invitation link's token is stored.
    invite_token_hash VARCHAR(64)  CHECK (invite_token_hash ~ '^[0-9a-f]{64}$'),
    invite_expires_at TIMESTAMPTZ,
    created_at        TIMESTAMPTZ  NOT NULL,
    updated_at        TIMESTAMPTZ  NOT NULL,
    version           BIGINT       NOT NULL,
    CONSTRAINT platform_admin_email_uk UNIQUE (email),
    CONSTRAINT platform_admin_active_ck CHECK (status <> 'ACTIVE' OR password_hash IS NOT NULL),
    CONSTRAINT platform_admin_invited_ck CHECK (
        (status = 'INVITED') = (invite_token_hash IS NOT NULL AND invite_expires_at IS NOT NULL))
);
CREATE UNIQUE INDEX platform_admin_invite_uk ON identity.platform_admin (invite_token_hash)
    WHERE invite_token_hash IS NOT NULL;

-- The second step of signing in: at most one open code per admin. The code is hashed together with
-- the random token the browser holds, so the table alone is not enough to guess it.
CREATE TABLE identity.admin_login_code (
    admin_id   UUID        PRIMARY KEY REFERENCES identity.platform_admin (id),
    token_hash VARCHAR(64) NOT NULL CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    code_hash  VARCHAR(64) NOT NULL CHECK (code_hash ~ '^[0-9a-f]{64}$'),
    attempts   INTEGER     NOT NULL CHECK (attempts >= 0),
    expires_at TIMESTAMPTZ NOT NULL
);
CREATE UNIQUE INDEX admin_login_code_token_uk ON identity.admin_login_code (token_hash);

-- Everything admins do. The app only adds to it, and the database refuses anything else.
CREATE TABLE identity.admin_action (
    id          UUID          PRIMARY KEY,
    admin_id    UUID          NOT NULL,
    admin_email VARCHAR(254)  NOT NULL,
    action      VARCHAR(40)   NOT NULL,
    target_id   UUID          NOT NULL,
    target_name VARCHAR(254)  NOT NULL,
    reason      VARCHAR(1000),
    created_at  TIMESTAMPTZ   NOT NULL
);
CREATE INDEX admin_action_created_ix ON identity.admin_action (created_at DESC, id DESC);
CREATE INDEX admin_action_target_ix ON identity.admin_action (target_id, created_at DESC, id DESC);

CREATE FUNCTION identity.refuse_admin_action_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'identity.admin_action is append-only';
END;
$$;
CREATE TRIGGER admin_action_append_only
    BEFORE UPDATE OR DELETE OR TRUNCATE ON identity.admin_action
    FOR EACH STATEMENT EXECUTE FUNCTION identity.refuse_admin_action_change();

-- How many codes were sent to an admin, in the counter table of login throttling (ADR 0016).
ALTER TABLE identity.login_attempt_window DROP CONSTRAINT login_attempt_window_key_kind_check;
ALTER TABLE identity.login_attempt_window ADD CONSTRAINT login_attempt_window_key_kind_check
    CHECK (key_kind IN ('EMAIL', 'IP', 'SIGNUP_EMAIL', 'SIGNUP_IP', 'ADMIN_CODE'));
