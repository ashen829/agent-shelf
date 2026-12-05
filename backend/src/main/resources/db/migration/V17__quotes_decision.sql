-- Quotes (M5 slice 2, ADR 0013): the supplier approves, with or without changes, or rejects a
-- quote. The agent's request stays exactly as it was; the supplier's final lines are stored beside
-- it, so the inbox can show both.
ALTER TABLE quotes.quote
    ADD COLUMN decided_at            TIMESTAMPTZ,
    ADD COLUMN decided_by            UUID,
    ADD COLUMN supplier_message      VARCHAR(1000),
    ADD COLUMN final_subtotal_amount NUMERIC(17,4) CHECK (final_subtotal_amount >= 0),
    ADD CONSTRAINT quote_decision_ck CHECK (
        (status IN ('APPROVED', 'REJECTED')) = (decided_at IS NOT NULL AND decided_by IS NOT NULL)
        AND (status = 'APPROVED') = (final_subtotal_amount IS NOT NULL));

ALTER TABLE quotes.quote_item
    ADD COLUMN removed                 BOOLEAN       NOT NULL DEFAULT FALSE,
    ADD COLUMN final_quantity          INTEGER CHECK (final_quantity >= 1),
    ADD COLUMN final_unit_price_amount NUMERIC(17,4) CHECK (final_unit_price_amount > 0),
    ADD COLUMN final_line_total_amount NUMERIC(19,4) CHECK (final_line_total_amount > 0);
