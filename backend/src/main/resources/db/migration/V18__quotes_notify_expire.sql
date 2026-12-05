-- Quotes (M5 slice 3, ADR 0014): a digest email tells suppliers about new quotes, and a background
-- job stores EXPIRED on pending quotes that ran out of time.
ALTER TABLE quotes.quote ADD COLUMN notified_at TIMESTAMPTZ;

-- Quotes that existed before this migration were seen in the inbox: nobody gets an email for them.
UPDATE quotes.quote SET notified_at = now();

-- The digest: pending quotes nobody was told about yet, oldest first. Small, because most quotes
-- are notified within minutes.
CREATE INDEX quote_unnotified_ix ON quotes.quote (created_at) WHERE notified_at IS NULL AND status = 'PENDING';
-- Expiry: pending quotes by the time they run out.
CREATE INDEX quote_pending_expires_ix ON quotes.quote (expires_at) WHERE status = 'PENDING';
