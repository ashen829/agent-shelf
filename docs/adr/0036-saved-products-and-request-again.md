# 0036: Saved products and "Request again"

- Status: Accepted
- Date: 2026-12-29

## Context
Buyers of wholesale goods come back for the same products. The request (basket) lives in one browser tab on
purpose (ADR 0032), so it is no place to keep products. Old lists must not show what a supplier has hidden or
taken down since.

## Decision
- **Saved products are in the database,** in `marketplace.saved_product`: buyer, product, the name the buyer saw
  and the time. The list follows the buyer to every device. At most 500 per buyer.
- **Prices and stock are never copied.** Each time the list opens, products are read as a search would show them
  now, with the same rules for hidden prices. What can't be found any more shows only its saved name.
- **"Request again" only fills the request.** The server returns the lines of the buyer's own quote with today's
  products; the browser puts them into the basket under a new reference. The buyer checks and sends it, and every
  rule is checked then. It is offered once a quote is answered or expired, so a waiting one isn't asked twice.
- **Only the buyer sees the list.** Suppliers and assistants are not told what is saved.

## Options considered
- **Saving in the browser:** no table, but lost with the browser and not on the phone.
- **Sending the old quote again with one click:** faster, but prices, stock and rules may have changed.

## Consequences
- The privacy notice names saved products. Deleting a buyer must delete the rows too (no foreign key: another
  module owns buyers).
- Alerts on price or stock can use this table later.
