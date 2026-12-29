# Roadmap

## How we build
- One milestone at a time. Don't start the next one until the current one meets its "Done when".
- Inside a milestone, build small vertical slices: migration, domain, API, UI and tests together.
- Every milestone ends with all checks green, docs updated, a short demo and a git tag
  (`v0.1.0`, `v0.2.0` and so on).
- Ideas that come up mid-milestone go to "Later" below, not into the current milestone.

## M0: Foundation (walking skeleton)
Status: done, 2026-11-09, tagged `v0.1.0`.

Scope:
- Repo structure, Maven backend with Spring Boot and Spring Modulith, Angular app shell
- `infra/docker-compose.yml` with PostgreSQL. Flyway baseline migration.
- CI pipeline: build, format check, lint, NullAway, module verification, tests,
  Playwright smoke test
- Health checks, structured logging, request IDs, global error handling
- `identity` module: supplier signup and login, plus an empty dashboard layout
- ADRs: 0001 modular monolith, 0002 authentication, 0003 background jobs, 0004 UI library

Done when:
- One documented command starts everything locally.
- A supplier can sign up, log in and see the empty dashboard.
- CI is green on the main branch.

## M1: Catalog
Status: done, 2026-11-20, tagged `v0.2.0` (Excel import in `v0.2.1`).

Scope:
- Product create, read, update and delete
- CSV import as a background job, with a column-mapping screen and an error report
- Product list with search, filters and pagination
- Excel import (.xlsx, first sheet) as a small follow-up slice (M1.1)

Done when:
- A supplier imports 500 products from a CSV, fixes the reported errors and searches them.
- Tenant isolation tests pass.

## M2: AI cleanup
Status: done, 2026-12-03, tagged `v0.3.0`. Measured with the real API: 487 messy products
cost $0.03 (ADR 0006).

Scope:
- `ProductEnrichmentModel` port and Claude adapter (Message Batches API, cached prompt)
- Suggestion review screen: approve, reject and bulk approve
- Token and cost tracking per job

Done when:
- Suggestions for 500 products cost under $1.
- Approved suggestions update products. Rejected ones change nothing.

## M3: Rules engine
Status: done, 2026-12-05. Quantity prices, order rules and the order check all go through
`PriceCalculator` (ADRs 0007 and 0008).

Scope:
- Quantity price tiers, minimum order value, maximum discount, delivery areas, quote expiry
- Rules editing screens in the dashboard

Done when:
- `PriceCalculator` passes unit tests for every rule and edge case.
- A supplier can edit rules and see example prices update.

## M4: Agent gateway (read-only)
Status: done, 2026-12-05. Checked with Claude Code against the Docker stack: it found a product and
priced 50 and 100 units correctly (quantity prices applied), and checked stock. Revoked keys and
over-limit calls are covered by integration and browser tests (ADRs 0009, 0010 and 0011).

Scope:
- MCP server with tools `search_products`, `get_product`, `get_price`, `check_stock`
- Buyer agent API keys (create, list, revoke) with rate limits
- Logging of every tool call

Done when:
- Claude connects to the MCP server, finds products and gets correct prices.
- Revoked keys and over-limit calls are rejected.

## M5: Quotes
Status: done, 2026-12-05. Checked with Claude Code against the Docker stack: it requested a quote
for 60 units at the quantity price, the supplier got the email digest, approved the quote with a
lower price in the dashboard, and the agent saw `APPROVED` with the new price. Rejection, expiry and
refusals are covered by integration and browser tests (ADRs 0012, 0013 and 0014).

Scope:
- Tools `request_quote` and `get_quote_status`
- Approval inbox: approve, edit or reject quotes
- Email alerts for new quotes and a background job that expires old quotes

Done when:
- An agent requests a quote, the supplier approves it, and the agent sees `APPROVED`.

## M6: Insights and hardening
Status: done, 2026-12-21. Scope changed the same day so the marketplace work can start: demo data
moved to M7, staging and tracing to M8, production and the demo video to M10.

Scope:
- Insights dashboard: top searches, searches with no results, quotes per agent, approval rate
  (done: slice 1, ADR 0015)
- Security review and a load test of the MCP tools (done: security review in slice 2a; load
  test in slice 3, ADR 0018, `docs/load-test.md`: p95 8.8 ms at 50 searches per second)
- ~~Deployment to staging and production~~: staging moved to M8, production to M10
- Demo data (a fake wholesaler with about 500 messy products) and a 60-second demo video
- UI redesign before launch (ADR 0019), in four slices: foundation and dashboard (slice 4a, done),
  catalog pages with import warnings and the quantity price floor (slice 4b, done), quotes,
  rules, agent access, insights and AI suggestions (slice 4c, done), sign-up/login, a faster first
  load and accessibility checks on every page (slice 4d, done)

Done when:
- ~~The app runs in production.~~ Moved to M10.
- ~~Search handles 50 requests per second with p95 latency under 300 ms.~~ Met locally (slice 3);
  confirm against staging in M8.
- ~~The demo video is recorded.~~ Moved to M10.

## After M6: the marketplace (M7–M10)
Decided 2026-12-21. AgentShelf grows from one connector per supplier into a marketplace:
suppliers from any industry list their products, and buyers connect one MCP connector from
Claude, ChatGPT or any other AI assistant to search every listed supplier and request quotes.
The golden rules still hold: no payments, and every quote needs the supplier's approval.

Each milestone starts with its ADRs and a slice plan. M8 puts the app on staging for pilot
suppliers. Changed 2026-12-29: the marketplace (M9) is built without waiting for the pilots; their
feedback shapes it before launch instead of deciding whether it is built.

## M7: Flexible product data
Progress (ADRs 0020–0024):
- Slice 7a, categories with field templates and starter templates: done.
- Slice 7b, field values on products, field filters and a request body limit: done.
- Slice 7c, importing field values from price lists: done.
- Slice 7d, product photos (upload, background processing, alt text, order, delete), behind
  `AGENTSHELF_MEDIA_ENABLED`: done.
- Slice 7d.2, video links, bulk photo upload by SKU and thumbnails in the product list: done.
- Slice 7e, product location (PostGIS, product form and price list columns): done.
- Slice 7f, MCP tools with categories, field filters, distance search, media links and location: done.
- Slice 7g, AI suggestions for empty custom fields: done.
- Slice 7h, demo data for four industries (`infra/demo/`) and the load test with 100,000 products
  (p95 28 ms, `docs/load-test.md`): done. M7 is finished.

Scope:
- Categories with field templates. Suppliers can edit them, and starter templates cover common
  industries (vehicles, groceries, electronics, furniture, spare parts, school items, rooms and stays).
- Custom fields on every product: text, long text, number with a unit, yes/no, date, choice list
  and location (place name and coordinates). The server checks each value against the template.
- Photos and videos stored behind the file storage port. The server checks the real file type and
  size, re-encodes images, removes their metadata (such as GPS location) and makes thumbnails.
  Media is served from a separate domain, never from the app's own origin.
- Import: extra columns in a price list become custom fields. Photos are uploaded in the
  dashboard; importing them from links in the file needs SSRF protection (decide in the ADR).
- MCP: `search_products` filters by custom fields and by distance from a place; `get_product`
  returns the fields and links to the media.
- AI cleanup suggests values for empty custom fields; the supplier still approves each one.
- Demo data (moved from M6): a script that loads fake suppliers from several industries, each
  with messy products, custom fields and photos. Local and staging databases only.
- ADRs: custom field storage and search, media storage and serving, location search.

Done when:
- ~~Suppliers from three different industries (for example vehicles, groceries and hotel rooms)
  set up templates, import products with custom fields and add photos, and an agent finds their
  products by a custom field and by distance.~~ Met: `demo-data.e2e.ts` does this on every CI run.
- ~~Wrong file types, oversized files and disguised files are refused, with tests for each.~~ Met.
- ~~Search keeps p95 under 300 ms at 50 requests per second with 100,000 products that have custom
  fields.~~ Met locally (28 ms); M8 repeats it on staging.

## M8: Staging and pilot suppliers
Scope:
- Deployment to a staging environment (moved from M6): HTTPS, secrets from the environment,
  real SMTP, file storage for media, database backups with a tested restore, and deploys from CI.
- OpenTelemetry tracing (moved from the M0 follow-ups), with logs, metrics and traces collected
  in one place and alerts on errors and slow responses.
- The load test runs against staging.
- 3–5 pilot suppliers use the app on staging with their own products. Their feedback shapes M9
  before launch.
- ADR: hosting, deployment and backups.

Progress:
- Slice 8a, deployment files, encrypted backups, deploys from CI (ADR 0025): done and tested in CI,
  including a restore. Waits for a server: see `launch-checklist.md`.
- Slice 8b, metrics, traces, logs and alerts (ADR 0026): done and tested in CI. Waits for a provider.

Done when:
- A push to `main` deploys to staging, and a restore from backup has been tested.
- Search keeps p95 under 300 ms at 50 requests per second on staging.
- At least three pilot suppliers have imported their products, and their answer on public
  listing is written down.

## M9: Marketplace connector
Scope:
- Supplier listing: opt in, a public profile (name, logo, location, categories, delivery areas),
  and a choice of which fields are public. Prices that need approval stay quote-only.
- Supplier verification before listing, done by AgentShelf staff on a small admin console
  (a new platform admin role). Staff can suspend a supplier or a buyer.
- One public MCP endpoint that searches every listed supplier. Each result names its supplier,
  and each supplier's own rules set its prices.
- Buyer accounts with OAuth 2.1 sign-in (the MCP authorization spec), so ChatGPT, claude.ai and
  other clients can add the connector. Per-supplier API keys keep working.
- `request_quote` across suppliers: a basket becomes one quote per supplier, and each supplier
  approves its own quote.
- Fair, documented ranking. Any paid placement is labelled.
- Abuse controls: rate limits per buyer, reporting a listing, and audit logs of admin actions.
- Terms of service, a supplier listing agreement and a privacy notice, reviewed by a lawyer.
- ADRs: marketplace scope and ranking, buyer accounts and OAuth, supplier verification.

Built without waiting for the pilots (owner's decision, 2026-12-29), switched off by default
(`AGENTSHELF_MARKETPLACE_ENABLED`). Slices:
- 9a (done): ADRs 0027 to 0029 and this plan.
- 9b (done): supplier listing: profile, visibility choices, public fields, review request, dashboard page.
  9b.2 (done): the company logo, through the photo pipeline.
- 9c (done): platform admins, review, suspension, admin log and the console at `/admin`.
- 9d (done): buyer accounts: sign-up, login and profile at `/buyer`.
- 9e (done): OAuth: authorization server, consent page, connected assistants.
- 9f (done): marketplace search on `/mcp`: categories, search, product, price and stock across suppliers.
- 9g (done): baskets: one quote per supplier, with the buyer's contact details.
- 9h (done): limits per buyer, `report_listing`, reports in the console, insights.
- 9i (done): security review, its fixes, and the load test with many buyers.
- 9j (done): passwords are chosen after the emailed link, and can be reset (ADR 0030).
- 9k (done): drafts of the legal texts for a lawyer (`docs/legal/`). Not reviewed, not published.

Done when:
- Claude and ChatGPT add the connector with OAuth, search across at least three listed suppliers,
  and request a quote that the right supplier approves.
- Unlisted suppliers, private fields and other buyers' quotes never appear, with tests for each.
- ~~A security review of the public endpoint against the OWASP API Security Top 10 passes.~~ Done in 9i and 9j
  (`docs/security-review.md`). ~~The load test meets its target with many buyers at once.~~ Met locally (50 ms).

## M10: Public website and launch
Scope:
- A public website: for suppliers (what AgentShelf does, pricing, sign-up) and for buyers
  (step-by-step setup for Claude, ChatGPT and other assistants).
- Buyers can also search and request quotes on the website, for people without an AI assistant.
- Submit the connector to the Claude and ChatGPT connector directories, meeting their rules.
- Production deployment (moved from M6), on the same setup as staging.
- A 60-second demo video (moved from M6) of a buyer's AI assistant finding products across
  suppliers and a supplier approving the quote.
- Privacy-friendly analytics with consent, and pages that search engines can index.
- ADR: how the website is built and hosted (separate from the dashboard or not).

Slices (built ahead of M8's pilots, like M9):
- 10a (done): the public website with setup guides (ADR 0031).
- 10b (done): signed-in buyers search and request quotes on the website (ADR 0032).
- 10c (done): accepting the terms, with the version that was accepted (ADR 0033).
- 10d (done): production settings, and the material for the connector directories (`docs/connector-submission.md`)
  and the demo video (`docs/demo-video.md`).

Left for the owner, with accounts and settings only they have: the production server, trying the connector in the real
Claude and ChatGPT, the submissions and the recording. The full list is `docs/launch-checklist.md`.

Done when:
- A new buyer goes from the website to a connected AI assistant and a requested quote in under
  5 minutes, using only the website's instructions.
- ~~The website meets WCAG 2.2 AA, and its performance checks pass.~~ Met locally: automatic accessibility checks in the
  end-to-end tests, and on a simulated slow phone (1.6 Mbit/s, 4 times slower CPU) the main content shows in
  0.4 to 1.6 s with a layout shift of at most 0.022 (limits: 2.5 s and 0.1). Measure again in production.
- The connector is submitted to at least one AI connector directory.
- The app runs in production, and the demo video is recorded.

## M11: Chat on the website
Status: built, off by default (ADR 0034). Left for the owner: the lawyer and switching it on. Decided by the owner on 2026-12-29: open to visitors, with limits.

Scope:
- A chat page where buyers describe what they need and get products, prices and a suggested quote request, without
  connecting an assistant. Buyers check and send the request themselves.
- A few free questions a day for visitors, showing only suppliers who allow it, without prices.
- A monthly spending limit that holds with many questions at once.

Slices:
- ~~11a: ADR 0034 and this plan.~~ Done.
- ~~11b: the `chat` module for signed-in buyers: conversations that are kept, the Claude adapter with its tools, limits,
  spending.~~ Done, off by default.
- ~~11c: the chat page with streamed answers, product cards and past chats.~~ Done.
- ~~11d: a suggested request from the chat goes into the buyer's request.~~ Done.
- ~~11e: visitors: the suppliers' choice, the visitors' limits, and going on after signing up.~~ Done, off by default.
- 11f: ~~security review and its fixes, load test with a made-up AI, a test of the spending limit with many questions at
  once, the legal drafts, and the 40 questions with a script that asks them.~~ Done.
  With the real Claude 39 of 40 are right, no trick worked, and a question costs $0.0004 on average.

Done when:
- A visitor finds a product by describing it, signs up, and sends a quote request that the right supplier approves.
- At least 90% of a written set of 40 questions get a right answer from the real Claude, and no attempt to
  trick it shows hidden data or a made-up price on a card.
- The spending limit holds in a test with many questions at once, and the average cost per question is measured.
- The legal texts that cover the chat are approved.

## M12: Public storefront
Status: built, off by default (`AGENTSHELF_STOREFRONT_ENABLED`, ADR 0035). Decided by the owner on 2026-12-29: like a large
online shop, without payments. Open: real product photos, and suppliers who allow visitors.

Scope:
- A shop home page, categories with pictures, a product grid with filters and sorting, product and supplier pages, open
  to everyone.
- Suppliers choose whether visitors see their prices.
- Buyers save products and request an earlier quote again (ADR 0036).
- Products can have a minimum order quantity, and the search box suggests categories and names (ADR 0037).
- Buyers and suppliers write to each other on a quote, and suppliers make counter-offers (ADR 0038).
- Subcategories and filters by product details (ADR 0039), variants on one card, and comparing products (ADR 0040).

Later, each its own decision: orders with a status, then reviews; Sinhala and
Tamil; payments.

Done when:
- A visitor finds a product by category or words, opens it, and asks for a quote after signing up.
- No hidden price, stock or supplier can be seen or worked out from filters or order (tests).
- The pages meet WCAG 2.2 AA and work on a phone; search answers in under 300 ms (p95) over 100,000 products.

## Follow-ups from M0 (planned, not forgotten)
- ~~Throttle failed dashboard logins~~ (issue #8): done in M6 slice 2a, ADR 0016.
- ~~Email verification, so sign-up stops revealing registered emails~~: done in M6 slice 2b
  (ADR 0017).
- ~~Self-host the Roboto and Material Symbols fonts~~: done in M6 slice 2a (ADR 0004).
- ~~OpenTelemetry tracing~~: done in M8 slice 8b (ADR 0026).

## Later (not now)
ERP connectors (Odoo, SAP), ACP and UCP adapters, payments (AP2), semantic search,
multi-language support, bookings by date (hotels and rentals: until then, dates go in the quote
notes), supplier subscription plans and billing.
