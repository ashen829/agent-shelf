# 0012: Quote requests

- Status: Accepted
- Date: 2026-12-05

## Context
M5 lets an AI buying agent ask for a quote and the supplier decide on it. Everything in a request
comes from an agent, so it is untrusted. No money moves and nothing is accepted automatically: every
quote starts `PENDING`. This first slice covers the request, the status and a read-only inbox.

## Decision
- **Prices come from the server.** `request_quote` takes product IDs and quantities only. The
  `quotes` module prices them with `PriceCalculator` (tiers, maximum discount) and stores a snapshot
  of SKU, name, unit price, line total and the stock at that moment. Later price changes never alter
  a quote.
- **Orders the supplier would not accept are refused, with the reason.** Below the minimum order or
  an area the supplier does not deliver to: no quote is created. The message never repeats the
  agent's text.
- **Quantity above stock is accepted** and the line is flagged (`shortOnStock`). The supplier
  decides.
- **`buyerRef` is unique per agent.** The same request again returns the existing quote (a
  fingerprint of items, area and notes, ignoring order and the case of the area). The same `buyerRef`
  with a different request is refused. A unique index settles two requests at once.
- Marketplace quotes have two exceptions (ADR 0027): tighter limits, and no refusal below the minimum
  when prices are hidden.
- **At most 100 open quotes per agent**, so one key cannot flood an inbox. Open = `PENDING` and not
  expired.
- **Expiry is applied when reading.** A `PENDING` quote past `expires_at` reads as `EXPIRED`. The
  background job that stores the change comes with the email alerts (slice 3).
- **Limits on agent text:** `buyerRef` 64 characters and notes 1,000 (new lines allowed), area 100,
  no control characters elsewhere, 1 to 50 lines, quantity 1 to 10,000,000. The inbox shows agent
  text as plain text and labels it "From the agent".
- **The inbox list carries no lines.** The page loads one quote when it is opened.
- **Behind a flag**, `AGENTSHELF_QUOTES_ENABLED` (default `false`): the tools exist only when it is
  on. It is switched on in slice 3, when suppliers can also act on quotes. The REST inbox is always
  there.
- The `QuoteRequested` event is not published yet, because nothing listens. It arrives with the
  email alerts.

## Consequences
- The supplier sees a quote exactly as the agent was told, whatever changes in the catalog later.
- A retrying agent can't create duplicates, and a reused reference can't hide a different order.
- A request is refused rather than half-accepted, so every quote in the inbox is one the supplier's
  rules allow.
- The flag adds a switch to remove in slice 3.
