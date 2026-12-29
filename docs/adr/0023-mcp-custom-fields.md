# 0023: MCP tools for categories, custom fields, media and location

- Status: Accepted
- Date: 2026-12-21

## Context
With custom fields (ADR 0020), media (ADR 0021) and locations (ADR 0022), an agent needs to know
which fields a supplier's categories have before it can filter by them. It also needs to receive
fields, photos and location in a form it can use. The tools must stay read-only except
`request_quote`, must never call an LLM, and must treat supplier-written text as untrusted data.
MCP clients usually read a server's tool list once, so the list of tools must not change from one
supplier to another.

## Decision
- **New read-only tool `list_categories`:** the categories of the key's supplier, with product counts
  and each field's key, label, type, unit and choices. Paginated like `search_products`.
- **`search_products` gains:**
  - **`filters`:** an object from field key to a value. The value is the exact text or choice, true
    or false for yes/no, a list (any of them) for choice fields, or `{min, max}` for numbers and
    dates.
    - Filters need a `category`, because keys belong to a category's template.
    - At most 10 filters.
    - An unknown key or a wrong value type is an error that lists the category's valid fields, so
      the agent can correct itself.
  - **`latitude`, `longitude` and `radiusKm`** (ADR 0022).
- **Search results stay light:** ID, name, unit, from-price and in stock as today, plus the category,
  one thumbnail link and, when searching by place, the distance in km.
- **`get_product` returns everything:**
  - the custom fields with labels and units;
  - photo links (large and thumbnail) with alt text;
  - video links;
  - the location name and coordinates.

  Long text is cut at 2,000 characters, and the cut is marked.
- **Supplier-written text stays data.** Field values, labels, alt text and location names go back as
  structured JSON values, never mixed into tool descriptions or instructions. Agents get them as
  data, as they get product names today.
- **Insights record the filters:** each `agent_event` stores the filter keys and values (cut to
  limits) and whether a place was used. Demand gaps can then show what buyers filtered for and
  didn't find, for example "automatic, under 50,000 km".

## Options considered
- **One `list_categories` tool and generic filters (chosen):** a fixed tool list that works for
  every supplier and every client, with errors that help the agent correct itself.
- **One tool per category** (`search_vehicles` and so on): clearer for an agent, but the tool list
  would change per supplier and per template edit, which clients cache and don't expect.
- **Free-text search only:** simpler, but agents couldn't ask exact questions such as "year 2018 or
  newer", and results would be less precise.

## Consequences
- Agents can ask precise questions in any industry with the existing tools plus `list_categories`.
- Wrong filters fail with a helpful message instead of returning nothing silently.
- Result size grows with photos and fields. The limits on fields, text and photos keep responses
  bounded.
- Each supplier names its own fields. In the marketplace (M9), filtering across suppliers depends on
  shared keys from the starter templates and needs its own ADR.

## Settled while building slice 7f (2026-12-29)
- `query` is optional: a category or a place is enough. A search with none of them is refused.
- Category names match ignoring case, in every search.
- `list_categories` returns at most 20 categories a page, because templates can be long.
- Insights keep filters in words ("at least 2018", "Diesel or Hybrid") and group searches by words,
  category, filters and place. The coordinates are not kept: they could say where a buyer is.
