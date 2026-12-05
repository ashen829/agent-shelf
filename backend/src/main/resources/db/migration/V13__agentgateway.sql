-- Buyer agents (M4 slice 1, ADR 0009): one row per API key an AI buying agent uses to reach a
-- supplier's catalog. Only the SHA-256 hash of the key is stored; `key_prefix` (the first
-- characters, shown in the dashboard) helps the supplier tell keys apart. A revoked key stays as
-- a row so the list keeps its history.
CREATE SCHEMA IF NOT EXISTS agentgateway;

CREATE TABLE agentgateway.buyer_agent (
    id          UUID        PRIMARY KEY,
    supplier_id UUID        NOT NULL,
    name        VARCHAR(60) NOT NULL,
    key_prefix  VARCHAR(12) NOT NULL,
    key_hash    VARCHAR(64) NOT NULL CHECK (key_hash ~ '^[0-9a-f]{64}$'),
    status      VARCHAR(10) NOT NULL CHECK (status IN ('ACTIVE', 'REVOKED')),
    revoked_at  TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL,
    updated_at  TIMESTAMPTZ NOT NULL,
    version     BIGINT      NOT NULL
);

-- Every call looks the agent up by the hash of its key.
CREATE UNIQUE INDEX buyer_agent_key_hash_uk ON agentgateway.buyer_agent (key_hash);
-- The dashboard list, newest first, and the count of active keys.
CREATE INDEX buyer_agent_supplier_ix ON agentgateway.buyer_agent (supplier_id, created_at DESC);
