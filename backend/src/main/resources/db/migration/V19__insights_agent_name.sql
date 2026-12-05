-- Insights dashboard (M6 slice 1, ADR 0015): events keep the name the agent key had at the time of
-- the call, so insights can show it without asking the gateway. Rows from before this migration get
-- the key's current name, once.
ALTER TABLE insights.agent_event ADD COLUMN agent_name VARCHAR(60);

UPDATE insights.agent_event e
SET agent_name = b.name
FROM agentgateway.buyer_agent b
WHERE b.id = e.buyer_agent_id;

UPDATE insights.agent_event SET agent_name = 'Unknown agent' WHERE agent_name IS NULL;

ALTER TABLE insights.agent_event ALTER COLUMN agent_name SET NOT NULL;

-- The dashboard's search tables: one supplier's searches in a time range.
CREATE INDEX agent_event_search_ix ON insights.agent_event (supplier_id, created_at)
    WHERE tool = 'search_products';
