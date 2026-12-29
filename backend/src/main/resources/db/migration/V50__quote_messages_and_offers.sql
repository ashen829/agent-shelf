-- Messages on a marketplace quote, and counter-offers the buyer answers (ADR 0038).

-- An offer uses the columns of the supplier's decision (final_*, decided_*, supplier_message): it is
-- one, only that the buyer still has to agree. answered_at says when the buyer did or didn't.
ALTER TABLE quotes.quote
    ADD COLUMN answered_at TIMESTAMPTZ,
    ADD COLUMN offer_count INTEGER NOT NULL DEFAULT 0 CHECK (offer_count BETWEEN 0 AND 10),
    DROP CONSTRAINT quote_status_check,
    ADD CONSTRAINT quote_status_ck CHECK (
        status IN ('PENDING', 'OFFERED', 'APPROVED', 'REJECTED', 'DECLINED', 'EXPIRED')),
    DROP CONSTRAINT quote_decision_ck,
    ADD CONSTRAINT quote_decision_ck CHECK (
        (decided_at IS NULL) = (decided_by IS NULL)
        AND CASE status
              WHEN 'PENDING' THEN decided_at IS NULL AND final_subtotal_amount IS NULL
              WHEN 'REJECTED' THEN decided_at IS NOT NULL AND final_subtotal_amount IS NULL
              -- Expired as a request, or as an offer.
              WHEN 'EXPIRED' THEN (decided_at IS NULL) = (final_subtotal_amount IS NULL)
              ELSE decided_at IS NOT NULL AND final_subtotal_amount IS NOT NULL
            END),
    -- Only a marketplace buyer can answer an offer.
    ADD CONSTRAINT quote_offer_ck CHECK (
        (offer_count = 0 OR buyer_company IS NOT NULL)
        AND (status <> 'DECLINED' OR answered_at IS NOT NULL));

-- Expiry also ends offers nobody answered.
DROP INDEX quotes.quote_pending_expires_ix;
CREATE INDEX quote_open_expires_ix ON quotes.quote (expires_at) WHERE status IN ('PENDING', 'OFFERED');

CREATE TABLE quotes.quote_message (
    id          UUID          PRIMARY KEY,
    quote_id    UUID          NOT NULL REFERENCES quotes.quote (id),
    supplier_id UUID          NOT NULL,
    buyer_id    UUID          NOT NULL,
    author      VARCHAR(10)   NOT NULL CHECK (author IN ('BUYER', 'SUPPLIER')),
    -- The user or buyer who wrote it.
    author_id   UUID          NOT NULL,
    text        VARCHAR(1000) NOT NULL CHECK (text <> ''),
    created_at  TIMESTAMPTZ   NOT NULL,
    -- When the other side opened the conversation.
    read_at     TIMESTAMPTZ
);

-- The conversation, newest first.
CREATE INDEX quote_message_quote_ix ON quotes.quote_message (quote_id, created_at DESC, id DESC);
-- A supplier's quotes with unread messages.
CREATE INDEX quote_message_unread_ix ON quotes.quote_message (supplier_id, author, quote_id)
    WHERE read_at IS NULL;

-- What somebody still has to be told by email. A row goes once they were told or saw it themselves.
CREATE TABLE quotes.quote_news (
    quote_id     UUID        NOT NULL REFERENCES quotes.quote (id),
    recipient    VARCHAR(10) NOT NULL CHECK (recipient IN ('BUYER', 'SUPPLIER')),
    topic        VARCHAR(10) NOT NULL CHECK (topic IN ('MESSAGE', 'STATUS')),
    -- The buyer or the supplier.
    recipient_id UUID        NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (quote_id, recipient, topic)
);

CREATE INDEX quote_news_recipient_ix ON quotes.quote_news (recipient, recipient_id);
