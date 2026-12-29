# Product

## The problem
- Gartner predicts 90% of B2B buying will be handled by AI agents by 2028.
- Small suppliers aren't ready. Their product data is messy, and they can't connect to
  AI agents on their own.
- AI buying is still early, so AgentShelf must be useful today too: a clean catalog,
  a quote inbox and demand insights.

## Who pays
- Small and mid-size wholesalers and distributors.
- Start with free pilots for 3–5 suppliers, then charge a monthly fee per supplier.

## Features (each one ships in a milestone, see `ROADMAP.md`)
0. **Sign-up**: the supplier gets an email link, and choosing a password behind it creates the account.
   A forgotten password is replaced the same way (ADR 0030).
   The form answers the same for every address, so it never reveals who has an account (ADR 0017).
1. **Import**: CSV and Excel (.xlsx, first sheet) upload, a column-mapping screen, and an error report.
   Other columns can fill a category's fields or become new fields of it (M7 slice 7c, ADR 0024):
   every row goes into one category, or into the one in its category column. The screen suggests a
   type for each column, and Excel date cells become dates.
2. **AI cleanup**: Claude suggests fixes to names, units, categories, missing attributes and
   short descriptions, and flags duplicates and odd prices. The supplier approves or rejects
   each suggestion.
3. **Rules**: quantity price tiers (for example from 50 units, 170 each), minimum order value,
   maximum discount, stock, delivery areas and quote expiry.
4. **Agent gateway**: an MCP server with an API key and a rate limit per buyer agent.
5. **Approval inbox**: the supplier approves, edits or rejects quotes and gets an email digest of
   new ones (at most one every 5 minutes).
6. **Insights** (`GET /api/v1/insights?days=30`, 1 to 90 days; the page offers 7, 30 and 90): top
   searches, searches with no results (demand gaps), each with the category, field filters and
   whether a place was used, activity and quotes per agent, and the approval rate.
   The Dashboard shows the last 7 days and links to the page.
7. **Categories** (M7, slice 7a, ADR 0020): every product can belong to a category, and a category
   carries a field template (type, label, unit, choices, required). Suppliers edit templates on the
   dashboard's Categories page, or copy one of seven starter templates (vehicles, groceries,
   electronics, furniture, spare parts, school items, rooms and stays). A category is also created
   when a product, a price list or an approved AI suggestion names one that doesn't exist yet.
8. **Field values** (M7, slice 7b, ADR 0020): a product fills in its category's fields on the
   product form. The server checks every value against the template (type, limits, choices,
   required fields). Search also finds short field values, and the product list filters by them
   (`POST /api/v1/products/search`: exact values, any of several choices, number and date ranges).
   Moving a product to another category drops the values that category has no field for, after
   the supplier confirms.
9. **Product photos** (M7, slice 7d, ADR 0021; off unless `AGENTSHELF_MEDIA_ENABLED=true`): the
   product edit page takes JPEG, PNG and WebP photos (drop or pick several at once). The server
   checks the real file type, refuses images over 40 megapixels, then in a background job turns
   them upright, re-encodes them without metadata (no GPS location) and makes a 2000 px version
   and a 400 px thumbnail. Suppliers add alt text, reorder and delete photos. Limits: 10 MB a
   file, 20 photos a product, 2 GB a supplier, 30 uploads a minute. Photos are served from the
   storage's own origin under unguessable links, never from the app's origin.
10. **Video links and bulk photos** (M7, slice 7d.2, ADR 0021): a product also takes links to
    YouTube or Vimeo videos. The server accepts only exact hosts and link shapes, keeps the video
    ID and rebuilds the link itself; it never fetches it. Videos count toward the 20 items and are
    ordered, described and deleted like photos. On the product list, "Add photos by SKU" uploads
    many photos at once, each to the product its file is named after (`CHAIR-1.jpg`, and
    `CHAIR-1_2.jpg` or `CHAIR-1 (2).jpg` for more); the server does the matching. The list shows
    each product's first photo.
11. **Product location** (M7, slice 7e, ADR 0022): a product can have one location, a place name
    and coordinates (pasted from a map app as "latitude, longitude", kept to 6 decimals). The form
    says buyers' agents see it, so it is a business address. Price lists can fill it from a name
    column with latitude and longitude columns, or one "lat, lng" column; leaving the location
    columns out keeps the products' locations. Agents search by distance (slice 7f).
12. **Marketplace listing** (M9, slice 9b, ADR 0027 and 0029; off unless
    `AGENTSHELF_MARKETPLACE_ENABLED=true`): on the Marketplace page the owner writes the company's profile,
    chooses what strangers see (prices, stock quantities, locations; custom fields one by one in
    Categories) and sends it for a check. States: draft, in review, public, taken down, suspended.
    Everything starts hidden except the fields of starter templates. A new name, website or registration
    number of a public listing waits for staff while buyers see the old one. The logo (where images are
    switched on) goes through the photo pipeline and is public once ready; it can't change while staff
    check the listing.
13. **Staff console** (M9, slice 9c, ADR 0029) at `/admin`, for our own staff with accounts of their own.
    They sign in with a password and an emailed code, see suppliers waiting longest first, check the
    company against four points, and approve, send back, suspend or lift a suspension. They see only what
    buyers could see, without prices and stock. Suppliers get an email about each decision. Admins invite and
    disable each other. Every action is in a log that nobody can change. Staff also read and close buyers'
    reports, and look up and suspend buyers (slice 9h).
14. **Buyer accounts** (M9, slice 9d, ADR 0028; off with the marketplace) at `/buyer`: a buyer signs up with
    company, name, country and email, chooses a password behind the emailed link, and can change these details.
    Suppliers see them on the buyer's quotes. A buyer reaches no supplier or staff data, and one
    email can have both a buyer and a supplier account.
15. **Connected assistants** (M9, slice 9e, ADR 0028; off with the marketplace): Claude, ChatGPT or another
    allowed assistant opens our sign-in with OAuth. The buyer logs in and sees which assistant asks, who
    vouches for it, what it may do and where they go afterwards, then allows or refuses. On `/buyer/account`
    they see each connection and when it was last used, and can end it at once.
16. **Public website** (M10, ADR 0031) at `/for-suppliers`, `/for-buyers` and more: pages for suppliers and buyers, step-by-step setup for Claude,
    ChatGPT and Claude Code, how results are ordered and suppliers are checked, and contact. It says "free
    during the pilot"; the later price is open.
17. **Buying on the website** (M10, ADR 0032; off with the marketplace) at `/buyer`: a signed-in buyer searches
    every listed supplier by words and category, opens a product, checks the price of a quantity where the
    supplier shows prices, collects up to 50 products and asks each supplier for a quote in one go. What a
    supplier can't take stays in the request with the reason. "Quotes" lists what the buyer asked for here and
    through assistants. A product can be reported to staff. Searching by place and by custom fields works
    only through an assistant or the chat. Every word has to match, but small filler words such as "with" and "near" are
    ignored. When nothing matches, the page offers to ask the chat with the same words.
18. **Accepting the terms** (M10, ADR 0033; off until the texts are set): suppliers accept the supplier agreement
    and buyers the buyer terms when they choose their password. We store the version and the time. A new version
    shows a notice until it is accepted. The privacy notice is linked where we ask for personal data.
19. **Chat** (M11, ADR 0034; off by default) at `/buyer/chat`: a buyer describes what they need, and an AI finds it with
    the listed suppliers. The answer appears while it is written, with cards of the products it is about: price, stock
    and supplier come from the server. Past chats are kept until the buyer deletes them and open on every device. They
    show today's products and prices on the cards; the sentences stay as they were written. 50 questions a day, 20 in one chat.
    When the buyer names quantities, the answer suggests a request. One click puts it into the buyer's own request,
    which the buyer checks and sends.
    **Visitors** without an account can use it at `/chat` when `AGENTSHELF_CHAT_VISITORS_ENABLED` is on: 5 questions a day,
    only suppliers who allow visitors on their Marketplace page (off by default), 5 products per search, no prices or
    stock. The same browser finds its past chats again for up to 400 days after the last question. After signing in there,
    they belong to the buyer's account.
20. **Public shop** (M12, ADR 0035; off by default, needs the marketplace) at `/` and `/shop`, for everyone without an
    account: a home page, categories with pictures, a product grid with filters (category, price, in stock, city) and
    sorting, product pages with photos, quantity prices and similar products, and supplier pages. Only suppliers who
    allow visitors are in it. They choose separately whether visitors see prices and what is in stock; otherwise it says
    "Price by quote". "Ask for a quote" leads to the same product in the buyer account. Nothing is paid here.
21. **Saved products and "Request again"** (M12, ADR 0036): buyers keep up to 500 products in their account and see them
    with today's prices. An answered or expired quote can be asked for again: its products go into the request, what is
    no longer offered is named, and nothing is sent before the buyer checks it.
22. **Minimum order quantity** (M12, ADR 0037): a supplier can set the smallest quantity it sells of a product, on the form
    or by a column of the price list. Buyers, visitors, assistants and the chat see it, and a quote with less is refused.
23. **Suggestions while searching** (M12, ADR 0037): in the shop and on the buyers' search page, the box offers matching
    categories and product names after two letters.
24. **Messages and counter-offers** (M12, ADR 0038): buyer and supplier write to each other on a marketplace quote, as plain
    text. Instead of approving, the supplier can offer other quantities or prices, or fewer products; the buyer accepts or
    declines that on the website. Both get an email about news, at most every 5 minutes, without the other's words.
25. **Subcategories and filters by details** (M12, ADR 0039): a supplier can put a category under another one, in two levels.
    Looking in a category includes those under it. In a category, visitors and buyers filter by the fields that suppliers
    show in the marketplace, such as size or brand, with how many products have each value.
26. **Variants** (M12, ADR 0040): products of one category with the same variant group (on the form or by a column of the
    price list) are shown once, with the number of variants. The product page switches between them by what they differ in.
27. **Comparing** (M12, ADR 0040): up to 4 products next to each other, with prices, minimum, stock, delivery and all
    details, for visitors and buyers. Nothing is stored on the server.

Planned after M6 (see `ROADMAP.md`, M7–M10): suppliers from any industry with custom fields,
photos, videos and locations; one marketplace connector for every listed supplier, with OAuth
so ChatGPT, claude.ai and other assistants can connect; and a public website for suppliers
and buyers. Before the marketplace, the app goes to staging for pilot suppliers (M8).

## MCP tools
| Tool | Input | Returns |
|---|---|---|
| `list_categories` | page, size (up to 20) | Categories: name, the one it is part of, number of products, and each field's key, label, type, unit and choices |
| `search_products` | query?, category?, maxPrice? (per unit), currency? and supplierId? (marketplace), filters? (by field key, needs a category), latitude, longitude and radiusKm? (1–500, together), page, size | Products: id, name, unit, from-price, in stock, minimum order quantity, thumbnail link, and the distance in km when searching near a place |
| `get_product` | productId | Full details, quantity prices (after the maximum discount), field values, the other variants, photo and video links, and location |
| `get_price` | productId, quantity | Unit price and total after rules |
| `check_stock` | productId, quantity | `inStock`, `available` and the quantity in stock |
| `request_quote` | buyerRef, items (productId, quantity), deliveryArea, notes | quoteId and status `PENDING` |
| `report_listing` | reason, productId? or supplierId?, details? | Marketplace only. Tells our staff; nothing changes by itself |
| `get_quote_status` | quoteId | Status. Once approved: the final lines, prices and total, the new valid-until date and the supplier's message. Once rejected: the reason. `OFFERED`: what the supplier offers instead; only the buyer answers, on the website |

- `request_quote` and `report_listing` write data; no tool changes a product, price or listing.
- `search_products` needs a query, a category or a place. Near a place without a query, the nearest
  products come first.
- A wrong filter is refused with the category's valid fields or choices, so the agent can correct
  itself. Long text values are cut at 2,000 characters and marked `truncated`.
- Every call needs a buyer agent API key, which decides the supplier, or the access token of an assistant a
  buyer connected, which opens the marketplace.
- In the marketplace (M9, slice 9f, ADR 0027) the same tools cover every listed supplier. Products name their
  supplier; `get_product` adds the company's website, summary and delivery areas. What a supplier hides is
  missing (`priceByQuoteOnly`, `inStock` without a quantity) and can't be guessed from what matches.
  `maxPrice` needs a `currency`. Results come in the published order, at most 10 pages of 50. Searches there
  are not shown in suppliers' insights. Opened products, price and stock checks and quotes are, for all
  marketplace buyers together.
- Quotes in the marketplace (M9, slice 9g): one `request_quote` may hold products of up to 10 suppliers. Each
  gets its own `PENDING` quote; the answer lists the quotes and what was refused, with reasons. The supplier
  sees the buyer's company, name, country and email. A supplier who gives prices by quote only shows them
  with the approval or an offer, and the approved quote carries the supplier's contact address.
- Every input is validated, and every call is logged.

## Data model by module (starting point, refine as needed)
Every table also has `id` (UUID), `created_at`, `updated_at` and `version`.

**identity**
- `supplier`: name, slug, currency
- `app_user`: supplier_id, email, password_hash, role

**catalog**
- `product`: supplier_id, sku, name, description, category (the category's name), category_id,
  unit, base_price, stock_qty, min_order_qty, variant_group and the variant_key generated from it, status, attributes (JSONB: field key to value), location_name,
  latitude, longitude (all three or none), location (PostGIS point generated from them, GiST index)
- `category`: supplier_id, name (unique per supplier, ignoring case), parent_id (a category of the same supplier, two levels)
- `category_field`: supplier_id, category_id, field_key, label, field_type (`TEXT`, `LONG_TEXT`,
  `NUMBER`, `YES_NO`, `DATE`, `CHOICE`, `MULTI_CHOICE`), unit, required, position, choices,
  marketplace_visible
- `import_job`: supplier_id, file_name, status, rows_total, rows_failed, error_report,
  target_category_id, field_columns (JSONB: column to field key), values_skipped, and the columns
  of the location name, latitude, longitude or coordinates

**marketplace**
- `listing` (one per supplier): status (`DRAFT`, `IN_REVIEW`, `LISTED`, `UNLISTED`, `SUSPENDED`), name,
  website and registration_number (as written, and as last verified by staff), summary, city, country,
  contact_email, prices_visible, stock_visible, locations_visible, visitors_allowed, visitors_see_prices, submitted_at, staff_message
- `report`: listing_id, supplier_id and name, product_id and name (empty: about the supplier), buyer_id,
  company and email, reason, details, closed_at

**enrichment**
- `enrichment_job`: supplier_id, status, model, batch_id, products_total, products_failed,
  suggestions_created, suggestions_dropped, flags_created, input/output/cache token counts,
  cost_amount and cost_currency
- `product_suggestion`: supplier_id, enrichment_job_id, product_id, product_version, field,
  attribute_key and attribute_label (for a custom field), old_value, new_value, reason, confidence, status (`PENDING`, `APPROVED`, `REJECTED`, `OUTDATED`)

- `product_flag`: supplier_id, enrichment_job_id, product_id, other_product_id, kind
  (`DUPLICATE`, `ODD_PRICE`), reason, status (`OPEN`, `DISMISSED`)

**rules**
- `tier_schedule`: supplier_id, product_id, currency (one per product that has quantity prices;
  its version guards against two people saving at once)
- `price_tier`: supplier_id, tier_schedule_id, min_quantity, unit_price
- `supplier_rules`: supplier_id, currency, min_order_amount, max_discount_percent,
  quote_expiry_days (one per supplier; empty limits mean "no limit")
- `delivery_area`: supplier_id, supplier_rules_id, name, name_key (no areas: delivers anywhere)

**agentgateway**
- `buyer_agent`: supplier_id, name, key_prefix, key_hash, status (`ACTIVE`, `REVOKED`), revoked_at,
  last_used_at
- `agent_rate_window`: agent_id, supplier_id, window_kind (`MINUTE`, `DAY`), window_start,
  call_count (rate limit counters, deleted after two days)

**quotes**
- `quote`: supplier_id, buyer_agent_id, agent_name, buyer_ref (unique per agent and supplier), status,
  delivery_area, notes, subtotal and currency, item_count, request_fingerprint, expires_at,
  decided_at, decided_by, supplier_message (approval message or rejection reason), final_subtotal,
  notified_at (when the supplier was told about it)
- `quote` from the marketplace: buyer_agent_id is the buyer; buyer company, contact, country and email are
  copied at request time, with what the supplier hid then (prices, stock)
- `quote_item`: quote_id, supplier_id, position, product_id, sku, name, quantity, unit price, line
  total, tier_min_quantity, limited_by_max_discount, stock_at_request (a snapshot at request time),
  removed, final_quantity, final_unit_price, final_line_total (the supplier's decision or offer)
- `quote` with a counter-offer: offer_count (at most 10), answered_at (when the buyer accepted or declined)
- `quote_message`: quote_id, supplier_id, buyer_id, author (`BUYER`, `SUPPLIER`), author_id, text, read_at
- `quote_news`: quote_id, recipient, topic (`MESSAGE`, `STATUS`), recipient_id: who still gets an email; deleted once told

**identity** (sign-up)
- `pending_signup`: email, company_name, currency, token_hash, expires_at (a sign-up
  waiting for its email link; deleted when used or after 24 hours)
- `password_reset`: account_kind, account_id, token_hash, expires_at (one waiting link per account, 1 hour)

**media** (M7)
- `media_item`: supplier_id, product_id (none for a logo), kind (`PHOTO`, `VIDEO`, `LOGO`), status (`UPLOADED`, `READY`, `REJECTED`,
  `DELETED`), rejection_reason, content_type, original_key, large_key, thumbnail_key,
  original_bytes, stored_bytes, width, height, sha256, alt_text, position, video_provider
  (`YOUTUBE`, `VIMEO`), video_id. A photo has the file columns; a video has only its provider and
  ID. The original is kept privately until processed; deleted and rejected rows are cleaned up by
  a job.
- `upload_window`: supplier_id, window_start, uploads (the per-minute upload limit)

**chat** (M11)
- `conversation`: buyer_id or visitor_hash (the hash of a secret in the visitor's cookie), title, last_asked_at
- `question`: conversation_id, place, text, status (`ANSWERING`, `ANSWERED`, `DECLINED`, `FAILED`), answer, found (product
  IDs, numbered over the whole conversation), shown (numbers of the products in the answer), suggested and suggested_quantity (the request it suggests), model, tokens, cost_usd
- `daily_questions`: kind (buyer, visitor or network address), key (an ID or a hash), day, count; deleted after a day.
  `spending`: kind (month, buyers' day, visitors' month, visitors' day), window_start, amount_usd

**insights**
- `agent_event`: supplier_id, buyer_agent_id, agent_name, tool, query, category, filters
  (JSONB: field key to the value in words), near_place, result_count, outcome (`OK`,
  `REFUSED`, `NOT_FOUND`), duration_ms, created_at (one row per tool call; deleted after 90 days)

Quote status flow: `PENDING` → `APPROVED`, `REJECTED`, `EXPIRED` or, for marketplace quotes, `OFFERED`. An offer ends as
`APPROVED` (the buyer accepted), `DECLINED`, `REJECTED` (withdrawn) or `EXPIRED`.

## AI cleanup design
- One cached system prompt holds the role, the JSON output schema, the allowed categories and
  units, and the rule "never invent specs; mark unknowns".
- Each product's raw fields go in. JSON suggestions come out (field, new value, reason, confidence).
- Create a suggestion only when something actually changes.
- Fields: name, category, unit (from a fixed list), a short description where there is none, and
  values for empty custom fields of the product's category (not long texts).
  SKU, price and stock are never suggested.
- The supplier reviews suggestions on the AI suggestions page: approve, reject, or approve all
  (optionally only one field or a minimum confidence). Approving changes one field of the
  product, and only if that field hasn't changed since. Otherwise the suggestion is marked
  "not applied" and the product is left alone.
- Each check also flags products worth a second look: possible duplicates (nearly the same name
  and the same numbers in it) and odd prices (zero, or ten times above or below the median of
  their category and unit). The supplier can dismiss a flag. Flags never change a product.
- Each job shows what it cost.
- The server checks every suggestion again (allowed field, length, unit list, confidence of at
  least 0.5) and drops anything that breaks a rule. A unit is only filled in or respelled
  ("Nos" to "pcs"), never changed to a different unit. A custom field value must fit the field's
  type and choices, and a number or date must be written in the product's own text. Approving it
  only fills a field that is still empty.

## Demo data
`node infra/demo/load.mjs` signs up four made-up suppliers (vehicles, groceries, rooms and hardware;
750 products), creates their categories from the starter templates, imports messy price lists and
adds photos. It uses only the public API, so every rule applies, and ends by checking that an agent
finds products by a custom field and by distance. It prints the logins. Local and staging only.

## Demo scenario
1. A fake wholesaler with 500 hardware products and deliberately messy names (from the demo data).
2. Import the CSV, then approve the AI cleanup.
3. In Claude, ask: "Find 200 PVC pipes for delivery to my area, with the best bulk price."
4. Claude searches, gets the tier price and sends a quote request.
5. The supplier approves it in the dashboard, and Claude confirms it's approved.
6. Record it as a 60-second video for LinkedIn.
