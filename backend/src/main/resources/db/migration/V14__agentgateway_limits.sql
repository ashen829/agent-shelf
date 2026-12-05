-- Agent rate limits and "last used" (M4 slice 3, ADR 0010).
-- One counter row per agent, kind of window and window start. A call adds one with a single atomic
-- upsert, so the limit holds across backend instances. supplier_id is kept for tenant scoping and
-- for reading usage per supplier later. Old windows are deleted by a background job.
CREATE TABLE agentgateway.agent_rate_window (
    agent_id     UUID        NOT NULL,
    supplier_id  UUID        NOT NULL,
    window_kind  VARCHAR(6)  NOT NULL CHECK (window_kind IN ('MINUTE', 'DAY')),
    window_start TIMESTAMPTZ NOT NULL,
    call_count   BIGINT      NOT NULL CHECK (call_count > 0),
    PRIMARY KEY (agent_id, window_kind, window_start)
);

-- The cleanup job deletes by age.
CREATE INDEX agent_rate_window_start_ix ON agentgateway.agent_rate_window (window_start);

ALTER TABLE agentgateway.buyer_agent ADD COLUMN last_used_at TIMESTAMPTZ;
