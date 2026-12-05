-- One row for every tool call an AI buying agent makes (M4 slice 3b, ADR 0011). Insert-only. The
-- M6 insights dashboard reads it (top searches, searches with no results, calls per agent).
-- `query` and `category` are the agent's own text: untrusted data, capped at 200 characters before
-- they get here. Rows older than 90 days are deleted by a background job.
CREATE SCHEMA IF NOT EXISTS insights;

CREATE TABLE insights.agent_event (
    id             UUID         PRIMARY KEY,
    supplier_id    UUID         NOT NULL,
    buyer_agent_id UUID         NOT NULL,
    tool           VARCHAR(40)  NOT NULL,
    query          VARCHAR(200),
    category       VARCHAR(200),
    result_count   INTEGER,
    outcome        VARCHAR(10)  NOT NULL CHECK (outcome IN ('OK', 'REFUSED', 'NOT_FOUND')),
    duration_ms    BIGINT       NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL
);

-- A supplier's latest calls, and the dashboard's time ranges.
CREATE INDEX agent_event_supplier_created_ix ON insights.agent_event (supplier_id, created_at DESC);
-- The retention job deletes by age.
CREATE INDEX agent_event_created_ix ON insights.agent_event (created_at);
