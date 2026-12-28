-- Assistants that buyers connect with OAuth (M9 slice 9e, ADR 0028).
CREATE SCHEMA connect;

-- What a client's own metadata document said when it was last fetched.
CREATE TABLE connect.client (
    client_id     VARCHAR(500) PRIMARY KEY,
    name          VARCHAR(60)  NOT NULL,
    redirect_uris TEXT[]       NOT NULL,
    fetched_at    TIMESTAMPTZ  NOT NULL
);

-- One request to connect and, once the buyer allowed it, the connection. Tokens, codes and the
-- state of the consent page are kept only as SHA-256 hashes.
CREATE TABLE connect.connection (
    id                 UUID          PRIMARY KEY,
    client_id          VARCHAR(500)  NOT NULL REFERENCES connect.client (client_id) ON DELETE CASCADE,
    buyer_id           UUID          NOT NULL REFERENCES identity.buyer (id) ON DELETE CASCADE,
    redirect_uri       VARCHAR(500)  NOT NULL,
    client_state       VARCHAR(2000),
    code_challenge     VARCHAR(128)  NOT NULL,
    requested_scopes   VARCHAR(200)  NOT NULL,
    scopes             VARCHAR(200)  NOT NULL,
    consent_hash       VARCHAR(64),
    code_hash          VARCHAR(64),
    code_expires_at    TIMESTAMPTZ,
    code_used          BOOLEAN       NOT NULL DEFAULT false,
    access_hash        VARCHAR(64),
    access_expires_at  TIMESTAMPTZ,
    refresh_hash       VARCHAR(64),
    refresh_expires_at TIMESTAMPTZ,
    created_at         TIMESTAMPTZ   NOT NULL,
    connected_at       TIMESTAMPTZ,
    last_used_at       TIMESTAMPTZ,
    version            BIGINT        NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX connection_consent_uk ON connect.connection (consent_hash);
CREATE UNIQUE INDEX connection_code_uk ON connect.connection (code_hash);
CREATE UNIQUE INDEX connection_access_uk ON connect.connection (access_hash);
CREATE UNIQUE INDEX connection_refresh_uk ON connect.connection (refresh_hash);
CREATE INDEX connection_buyer_ix ON connect.connection (buyer_id, connected_at DESC);
CREATE INDEX connection_client_ix ON connect.connection (client_id);
CREATE INDEX connection_created_ix ON connect.connection (created_at);

-- Refresh tokens that were replaced. Seeing one again means that somebody has a copy.
CREATE TABLE connect.used_refresh_token (
    token_hash    VARCHAR(64) PRIMARY KEY,
    connection_id UUID        NOT NULL REFERENCES connect.connection (id) ON DELETE CASCADE,
    used_at       TIMESTAMPTZ NOT NULL
);
CREATE INDEX used_refresh_token_connection_ix ON connect.used_refresh_token (connection_id);
CREATE INDEX used_refresh_token_used_ix ON connect.used_refresh_token (used_at);

-- How often one network address made us fetch a client document in a 10 minute window.
CREATE TABLE connect.client_fetch_window (
    ip_hash      VARCHAR(64) NOT NULL,
    window_start TIMESTAMPTZ NOT NULL,
    fetch_count  INTEGER     NOT NULL,
    PRIMARY KEY (ip_hash, window_start)
);
CREATE INDEX client_fetch_window_start_ix ON connect.client_fetch_window (window_start);
