-- Visitors without an account may chat, with limits (M11 slice 11e, ADR 0034). Suppliers decide
-- whether visitors find them: off until they say so.
ALTER TABLE marketplace.listing ADD COLUMN visitors_allowed BOOLEAN NOT NULL DEFAULT false;

-- A chat belongs to a buyer, or to whoever has the visitor cookie with this hash.
ALTER TABLE chat.conversation
    ALTER COLUMN buyer_id DROP NOT NULL,
    ADD COLUMN visitor_hash VARCHAR(64),
    ADD CONSTRAINT conversation_owner_check CHECK (num_nonnulls(buyer_id, visitor_hash) = 1);

CREATE INDEX conversation_visitor_idx ON chat.conversation (visitor_hash, last_asked_at DESC, id)
    WHERE visitor_hash IS NOT NULL;
CREATE INDEX conversation_visitor_old_idx ON chat.conversation (last_asked_at)
    WHERE visitor_hash IS NOT NULL;

ALTER TABLE chat.daily_questions
    DROP CONSTRAINT daily_questions_kind_check,
    ADD CONSTRAINT daily_questions_kind_check CHECK (kind IN ('BUYER', 'VISITOR', 'ADDRESS'));

ALTER TABLE chat.spending
    ALTER COLUMN kind TYPE VARCHAR(20),
    DROP CONSTRAINT spending_kind_check,
    ADD CONSTRAINT spending_kind_check CHECK (kind IN ('MONTH', 'VISITORS_MONTH', 'VISITORS_DAY'));
