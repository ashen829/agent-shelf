-- What agents filtered for (M7 slice 7f, ADR 0023): field key to the value in words, such as
-- {"fuel": "Diesel", "year": "at least 2018"}. The agent's own text: untrusted, at most 10 entries,
-- keys of 40 and values of 100 characters, cut before they get here.
ALTER TABLE insights.agent_event
    ADD COLUMN filters JSONB NOT NULL DEFAULT '{}'::jsonb
        CONSTRAINT agent_event_filters_object CHECK (jsonb_typeof(filters) = 'object'),
    -- Whether the search was near a place. The place itself is not kept.
    ADD COLUMN near_place BOOLEAN NOT NULL DEFAULT false;
