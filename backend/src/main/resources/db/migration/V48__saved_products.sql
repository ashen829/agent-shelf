-- Products a buyer keeps for later (M12, ADR 0036). The name is what the buyer saw, so the list can still
-- say what it was after the product is gone. Nothing else is copied: price and stock are read when shown.
CREATE TABLE marketplace.saved_product (
    buyer_id     UUID         NOT NULL,
    product_id   UUID         NOT NULL,
    product_name VARCHAR(255) NOT NULL,
    saved_at     TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (buyer_id, product_id)
);
-- A buyer's list, newest first.
CREATE INDEX saved_product_newest_ix ON marketplace.saved_product (buyer_id, saved_at DESC, product_id);
