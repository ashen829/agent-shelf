# 0027: Marketplace: what is shared, how it is searched and ranked

- Status: Accepted
- Date: 2026-12-29

## Context
Until now an agent key opens one supplier. The marketplace lets one buyer search every supplier that
chose to be listed. Suppliers must control what strangers see, private data must not leak through
search, and the order of results must be fair and explainable.

## Decision
- **Opt in.** Nothing is public until a supplier fills in a listing, asks for a review and is verified
  (ADR 0029). They can take the listing down at any time, with effect on the next call.
- **New module `marketplace`** owns the listing (profile, visibility choices, status), and reports.
  The admin log is in `identity`, because inviting and disabling admins is logged too. It uses `identity`, `catalog`, `rules` and `media`. `agentgateway` asks it which suppliers
  are listed and what each shows. Everything is behind `AGENTSHELF_MARKETPLACE_ENABLED` (off).
- **What a supplier chooses:**

  | Data | Choice | Default |
  |---|---|---|
  | Prices | shown, or "by quote only" | by quote only |
  | Stock | quantity, or only in stock / out of stock | in stock / out of stock |
  | Product locations | shown or not | not shown |
  | Each custom field | public or private | private; fields of a starter template are public |

  SKU, name, description, category, unit, photos and videos are always shown.
- **Hidden means hidden everywhere.** A hidden value must not be guessable from which products match:
  - `maxPrice` leaves out suppliers whose prices are by quote only;
  - `maxPrice` needs a currency, because suppliers price in different ones;
  - filters accept public fields only, and a place only finds products whose location is shown;
  - words are matched against SKU, name and category only (a column of its own), because the
    dashboard's search text includes private field values;
  - with prices by quote only, `get_price` is refused, and a quote shows no price until the supplier
    approves it;
  - with quantities hidden, `check_stock` answers in stock or not, whatever quantity is asked.
- **Search reads the catalog directly**, limited to the listed suppliers' IDs. No copy of the
  products is kept, so prices, stock and unlisting are always current.
- **Categories match by name across suppliers,** ignoring case. A filter applies to each supplier whose
  category has that public field and accepts the value. The others are left out. If none accepts it,
  the answer lists the public fields that do exist.
- **Ranking,** the same for everyone and published on the website:
  1. nearest first, when searching near a place without words;
  2. otherwise products with every word in the name, before other matches;
  3. in stock before out of stock;
  4. suppliers take turns: each supplier's best match, then each one's second, and so on;
  5. ties are ordered by a mix of the product ID and the date, so no one is always first.

  **There is no paid placement.** Adding it needs a new ADR and a label on every paid result.
- **One endpoint.** `/mcp` serves both: an agent key opens its supplier as before, a buyer's OAuth
  token (ADR 0028) opens the marketplace. The tools are the same, and results name their supplier.
- **Quotes.** `request_quote` splits a basket into one quote per supplier. Each is checked by its own
  supplier's rules, so one can be refused while the others go through. Sending the same `buyerRef`
  again is safe for each. The supplier sees the buyer's company, contact name,
  country and email. A basket goes to at most 10 suppliers. The quotes belong to the buyer, not to the
  assistant that asked, and keep the buyer's details as they were. The buyer
  sees the supplier's contact email once a quote is approved, unless staff suspended the supplier since.
- **Logo.** Stored through the photo pipeline (ADR 0021). A new logo is public once processed, without
  waiting for staff: it is only shown beside the checked company name, and staff can suspend a
  listing that misuses one. It can't change while staff check the listing.
- **Insights.** A supplier sees how often its products were opened, priced and checked, for all marketplace
  buyers together. It doesn't see their searches, which cover many suppliers, or who looked.
- **Reading limits.** At most 10 pages of 50 results per search, so catalogs are harder to copy.

## Options considered
- **Query the catalog with a list of supplier IDs (chosen):** always current and simple. Needs care
  with hidden fields.
- **A published copy of public data:** private data could not leak from it, but every change needs a
  sync job, and an old price or a taken-down listing could stay visible for a while.
- **A second MCP endpoint for the marketplace:** clearer, but Spring AI runs one server per app, and
  buyers would see two addresses.
- **Relevance score from full-text search:** harder to explain to suppliers than the five rules.

## Consequences
- A supplier who hides prices still gets baskets below their minimum order. Refusing them would let an
  assistant find the price by trying quantities. The supplier sees "below your minimum" on the quote; the
  buyer is not told. For the same reason no request fails because its amount is too large.
- A buyer has at most 10 open quotes with one supplier and asks for at most 50 a day.
- The quote digest says "A marketplace buyer" instead of the name, because buyers choose their own.
- Agents don't find a product by a custom field's text in the marketplace. They use a filter.
- Tests must prove for every tool that unlisted suppliers and hidden values never appear or can be
  worked out.
- Taking turns needs all matches ranked, which costs time for very broad words. The load test (slice
  9i) checks the target of 300 ms at p95.
