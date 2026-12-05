# 0013: Approving and rejecting quotes

- Status: Accepted
- Date: 2026-12-05

## Context
A quote starts `PENDING` (ADR 0012). The supplier must decide on every one, and the agent must see
the result. Nothing is ordered and no money moves. The agent never decides anything.

## Decision
- **Approve with changes is one action.** The supplier sends the lines to approve, each with a
  quantity and a unit price. A line of the quote that is not sent is removed, and at least one line
  must stay. There is no separate "edited" state: the quote becomes `APPROVED`.
- **The request is never overwritten.** The agent's lines keep their original quantity, price and
  total. The supplier's final quantity, unit price and line total are stored beside them
  (`final_*`, `removed`), with the final total on the quote. The inbox shows both.
- **Supplier prices are free, but checked.** A unit price is above 0 with at most 4 decimals, a
  quantity is 1 to 10,000,000, and the total must fit. The minimum order and the maximum discount are
  not applied to the supplier's own choices. The page warns when the total is below the minimum.
  Line totals are exact (a whole quantity times a price with 4 decimals).
- **Approval restarts the validity.** `expires_at` becomes now plus the supplier's "quotes stay
  valid" days. A quote that has expired, or was already decided, can't be decided (422).
- **Reject needs a reason** of at most 1,000 characters. The agent sees it. An optional message of the
  same length goes with an approval. Both are cleaned like other free text (no control characters
  except new lines and tabs) and shown as data.
- **Lost updates:** both calls carry the `version` the supplier loaded. A different version is a 409
  and changes nothing. The page offers to load the latest version.
- **What the agent sees:** `get_quote_status` returns, for an approved quote, only the approved
  lines with their final quantity, price and total, the final total, the new `expiresAt` and the
  message. A rejected quote shows the original lines and the reason. The wording says nothing is
  ordered or reserved.
- Who decided and when are stored (`decided_by`, `decided_at`). Any signed-in user of the supplier
  can decide. The `QuoteApproved` and `QuoteRejected` events come with the email alerts (slice 3).

## Consequences
- The supplier can answer a request with a different offer, and the agent sees exactly that offer.
- The audit trail keeps what was asked, what was offered and by whom.
- Prices the supplier types are not limited by the discount rule. This is deliberate: it is the
  supplier's own business decision, and the server only checks that the numbers are valid.
