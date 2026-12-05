-- Failed login attempts (M6 slice 2, ADR 0016).
-- One counter row per kind of key (EMAIL or IP), key and 15-minute window. A failed login adds one
-- with a single atomic upsert, so the limit holds across backend instances. Keys are SHA-256 hashes,
-- so the table never holds an email or an IP address. Old windows are deleted by a background job.
CREATE TABLE identity.login_attempt_window (
    key_kind     VARCHAR(5)  NOT NULL CHECK (key_kind IN ('EMAIL', 'IP')),
    key_hash     VARCHAR(64) NOT NULL CHECK (key_hash ~ '^[0-9a-f]{64}$'),
    window_start TIMESTAMPTZ NOT NULL,
    fail_count   INTEGER     NOT NULL CHECK (fail_count >= 1),
    PRIMARY KEY (key_kind, key_hash, window_start)
);

-- The purge job deletes by window start.
CREATE INDEX login_attempt_window_start_ix ON identity.login_attempt_window (window_start);
