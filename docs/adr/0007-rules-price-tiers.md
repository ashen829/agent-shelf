# 0007: Rules module, quantity price tiers and the PriceCalculator

- Status: Accepted
- Date: 2026-12-03

## Context
M3 adds the supplier's business rules. The first one is quantity prices: "from 50 units, each
costs 170". Every price a buyer or an AI agent sees will come from one calculation, so the dashboard
preview, the agent gateway (M4) and quotes (M5) can never disagree. CLAUDE.md requires every rule
to be enforced on the server and every query to be scoped by supplier.

## Decision
A new `rules` module with a public `PriceCalculator`, and quantity prices stored per product.

How a price is worked out:
- **Tier prices are fixed unit prices**, not percentages. They match how wholesale price lists are
  written. A percentage limit comes later as "maximum discount".
- **The highest tier reached applies to all units.** 60 units with "from 50: 170" cost 60 × 170.
  Graduated pricing (the first 49 at the base price, the rest at 170) is rarer in wholesale and
  harder for buyers and AI agents to understand.
- **The price is never above the base price.** If the supplier lowers the base price below a tier
  later, the base price wins, and that tier is not reported as applied.
- Quantity must be 1 to 10,000,000. Money stays `BigDecimal` plus a currency code with at most four
  decimals, like product prices.

Rules for a saved list (`TierRules`, checked on every save and every preview): at most 10 tiers;
each starts at 2 or more units (the base price covers 1) and at a different quantity; each costs
more than 0, less than the base price and less than every tier below it. The server sorts the list
and says what to fix in plain words ("The price for 200 or more (LKR 175) must be lower than the
price for 50 or more (LKR 170).").

Data (`V11`): `rules.tier_schedule` (one row per supplier and product, with a version) and
`rules.price_tier` (the tiers), both with `supplier_id`. The list is saved as a whole with the
version the supplier loaded; a stale version is a 409 ("Someone else changed these quantity
prices"). A product that never had tiers is loaded with version `null` and saved with `null`.
Removing all tiers keeps the schedule row, so version numbers never go back. Versions are opaque
numbers: clients send back what they loaded.

API (`/api/v1/rules`): `GET` and `PUT /products/{id}/tiers`, `POST /price-preview` (tiers that are
not saved yet, or the saved ones, and up to 12 quantities), and `GET /tiers?productIds=` (which of
up to 100 products have tiers, for a marker in the catalog list).

**The preview comes from the server.** The dashboard's example table asks `POST /price-preview` as
the supplier types, so the frontend has no copy of the pricing rules and can't drift from them.
`PriceCalculator.calculate` is a pure function (unit-tested for every edge case);
`PriceCalculator.quote(supplierId, productId, quantity)` loads the saved tiers for M4 and M5.

The rules module reads products only through `CatalogApi` (`productPrice`), and the catalog
doesn't know about rules.

## Options considered
- **Percentage discounts per tier**: simple to explain, but suppliers think in prices, and rounding
  produces prices nobody typed. Kept for "maximum discount" (slice 2).
- **Graduated tiers**: fairer for the buyer on paper, but the total depends on a sum over bands,
  which agents and buyers misread. Can be added as a tier mode later.
- **Calculate the preview in the browser**: fewer requests, but a second copy of the pricing logic
  that has to be kept identical. A debounced request is cheap, and this way the preview is the
  truth.
- **Store tiers on the product**: fewer tables, but the catalog would own pricing rules, against the
  module boundaries. Rules own their tables and refer to products by ID.

## Consequences
- Easier: one calculation for dashboard, agents and quotes; tiers can't be saved in a state the
  calculator can't use; two people editing at once can't silently overwrite each other.
- Harder: every price shown to a buyer has to go through `PriceCalculator`. Reviewers should reject
  code that multiplies a base price directly.
- Watch: a tier price below a future "maximum discount" limit will need a check in slice 2.
- Not in this slice: minimum order value, maximum discount, delivery areas and quote expiry.
