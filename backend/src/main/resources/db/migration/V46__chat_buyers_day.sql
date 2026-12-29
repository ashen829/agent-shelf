-- Buyers get a daily limit of money too, so that one bad day can't use up the month (ADR 0034).
ALTER TABLE chat.spending
    DROP CONSTRAINT spending_kind_check,
    ADD CONSTRAINT spending_kind_check
        CHECK (kind IN ('MONTH', 'BUYERS_DAY', 'VISITORS_MONTH', 'VISITORS_DAY'));
