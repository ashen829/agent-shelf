-- Findings of the marketplace security review (docs/security-review.md).

-- A supplier who hides prices no longer refuses an order below the minimum: the refusal told the
-- price. The supplier sees it on the quote instead.
ALTER TABLE quotes.quote ADD COLUMN below_minimum BOOLEAN NOT NULL DEFAULT FALSE;

-- Wide enough for 50 lines of the largest quantity at the largest price, so a request never fails
-- on its amount (which would tell a hidden price). An approval still has its own limit.
ALTER TABLE quotes.quote ALTER COLUMN subtotal_amount TYPE NUMERIC(30,4);
ALTER TABLE quotes.quote_item ALTER COLUMN line_total_amount TYPE NUMERIC(30,4);

-- Open quotes of one buyer or agent key, and how many it asked for since a time.
CREATE INDEX quote_agent_created_ix ON quotes.quote (buyer_agent_id, created_at);
-- The digest goes supplier by supplier.
DROP INDEX quotes.quote_unnotified_ix;
CREATE INDEX quote_unnotified_ix ON quotes.quote (supplier_id, created_at)
    WHERE notified_at IS NULL AND status = 'PENDING';

-- The address approved buyers write to is checked by staff like the company name.
ALTER TABLE marketplace.listing ADD COLUMN verified_contact_email VARCHAR(254);
UPDATE marketplace.listing SET verified_contact_email = contact_email WHERE verified_at IS NOT NULL;
