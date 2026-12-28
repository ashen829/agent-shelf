-- insights module: a tool call that broke on our side is stored as FAILED. Before, it looked like OK.
ALTER TABLE insights.agent_event DROP CONSTRAINT agent_event_outcome_check;
ALTER TABLE insights.agent_event ADD CONSTRAINT agent_event_outcome_check
    CHECK (outcome IN ('OK', 'REFUSED', 'NOT_FOUND', 'FAILED'));
