-- Quotes from the marketplace (M9 slice 9g, ADR 0027): a buyer asks several suppliers at once, one
-- quote each. buyer_agent_id is then the buyer, so a quote outlives the assistant's connection.

-- Who asks, copied at request time. Set for marketplace quotes only; an agent key has a name instead.
ALTER TABLE quotes.quote
    ADD COLUMN buyer_company VARCHAR(100),
    ADD COLUMN buyer_contact VARCHAR(100),
    ADD COLUMN buyer_country VARCHAR(2),
    ADD COLUMN buyer_email   VARCHAR(254),
    -- What the supplier hid when it was asked: the buyer sees no price before the approval.
    ADD COLUMN prices_hidden BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN stock_hidden  BOOLEAN NOT NULL DEFAULT FALSE,
    ADD CONSTRAINT quote_buyer_complete_ck CHECK (
        num_nonnulls(buyer_company, buyer_contact, buyer_country, buyer_email) IN (0, 4));

-- One quote per buyer, supplier and buyerRef: the same reference covers the whole basket.
DROP INDEX quotes.quote_agent_buyer_ref_uk;
CREATE UNIQUE INDEX quote_agent_supplier_buyer_ref_uk
    ON quotes.quote (buyer_agent_id, supplier_id, buyer_ref);
