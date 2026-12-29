# Architecture

## Style: modular monolith
One deployable backend, split into modules with boundaries enforced by Spring Modulith.

- Simple to run, test and debug today.
- Clean boundaries keep the code maintainable as it grows.
- It scales by running more identical instances behind a load balancer.
- A module can be extracted into its own service later without a rewrite.

## Backend modules (`com.agentshelf.<module>`)
| Module | Owns | Public API (used by other modules) |
|---|---|---|
| `identity` | Suppliers, users, login, roles, tenant context; from M9 also buyers (ADR 0028), platform admins and the admin log (ADR 0029) | Current supplier and user; current buyer; current admin and `logAdminAction` |
| `catalog` | Products and import jobs; from M7 also categories with field templates and custom field values (ADR 0020) and location (ADR 0022) | Product queries; `ProductsImported` event |
| `media` (M7) | Product photos and video links, the photos' processing and storage behind the `FileStorage` port (ADR 0021) | `MediaApi` (ready photos and videos of products) |
| `enrichment` | AI cleanup jobs and suggestions | `SuggestionsReady` event |
| `rules` | Quantity price tiers, minimum order value, maximum discount, delivery areas, quote validity | `PriceCalculator` |
| `quotes` | Quote requests, the approval workflow, counter-offers and messages (ADR 0038) | `QuotesApi`, `QuoteConversations` (no events: the digest job polls, ADR 0014) |
| `agentgateway` | MCP server, buyer agent API keys, rate limits; from M10 also the buyers' website API (ADR 0032), from M12 the public shop's (ADR 0035) | `MarketplaceReader` (the marketplace as buyers may see it, for the chat) |
| `chat` (M11) | The chat on the website: conversations, questions and their cost, limits, the AI that answers (ADR 0034) | None (edge module) |
| `notifications` | Email to suppliers and buyers (quote digest, news on quotes), the `EmailSender` port | `EmailSender` |
| `insights` | Agent activity and demand gaps | Insight report (listens to events, reads quote counts) |
| `connect` (M9) | Buyers' AI assistants: OAuth sign-in, consent, tokens (ADR 0028) | Who an access token belongs to |
| `marketplace` (M9) | Suppliers' public listings, what they show, their review, and what buyers save (ADR 0027, 0029, 0036) | Which suppliers are public and what each shows; `SavedProducts`; `ListingDecided` event |
| `shared` | Tiny shared kernel: `Money`, ID types, error types | Keep it small |

Dependency direction (no cycles):
- `agentgateway` uses `catalog`, `rules` and `quotes`, from M7 `media` (ADR 0023), and from M9 `connect` and
  `marketplace`: an agent key opens its supplier, a buyer's access token every listed one (ADR 0027).
- `chat` reads the marketplace only through `agentgateway`'s `MarketplaceReader`, so the chat, the search page and the
  MCP tools hide the same things.
- `media` uses `catalog` to check that a product belongs to the supplier. `catalog` never uses
  `media`.
- `quotes` uses `catalog` and `rules`, and asks `marketplace` whether a supplier is suspended.
- `notifications` uses `quotes` and `identity` (a background job), reads suppliers' names from `marketplace`, and listens to it to tell
  suppliers what staff decided. `insights` listens to events to
  store them, and reads per-agent quote counts through `QuotesApi` to build its report (ADR 0015).
- `connect` uses `identity` for the signed-in buyer. Its OAuth addresses have a security chain of their own.
- `marketplace` uses `catalog` and `rules` to show a supplier what buyers will see, and `media` for the
  logo.
- Every module may use `identity` for tenant context and `shared`.
- Each kind of account reaches only its own endpoints: `/api/v1/admin/**` is for platform admins,
  `/api/v1/buyer/**` and `/api/v1/chats/**` for buyers, `/api/v1/visitor/chats/**` for anyone while visitors may chat, `GET /api/v1/shop/**` for anyone while the shop is open, the rest of `/api/**` for suppliers' users. Only code that is given a `CurrentAdmin` works across suppliers.

## Inside a module
```text
catalog/
  CatalogApi.java            public facade: the only class other modules call
  ProductsImported.java      public events
  internal/
    domain/                  entities, value objects, business logic
    application/             use cases and transactions
    persistence/             repositories and JPA mappings
    web/                     REST controllers and DTOs
```
- Classes in the module root are public. Everything under `internal/` is private to the module.
- Controllers stay thin: validate, call an application service, map the result to a DTO.
- Business logic lives in domain classes, not in controllers or repositories.
- Refer to another module's data by ID only. Never share entities across modules.
- Side effects in other modules use events with `@ApplicationModuleListener`. The Event
  Publication Registry stores events in the database so none are lost after a crash.

## Data
- PostgreSQL 18 with PostGIS 3.6 for product locations (ADR 0022). Each module owns its tables in
  its own schema (for example `catalog.product`).
- No cross-module joins and no foreign keys across modules. Reference by ID.
- UUID primary keys (time-ordered). Every table has `created_at`, `updated_at` and `version`.
- Flyway migrations. Never edit a migration that has already run.
- Text that users sort by (names, SKUs) uses the ICU collation `und-x-icu`, so lists sort the way
  people read them ("anchor" < "Brick"). The database default sorts by raw character codes.
- Money is `NUMERIC` plus a currency code, sent to clients as decimal text (never a float).
- Product search: a generated `search_text` column (lower-case SKU, name, category) with a
  `pg_trgm` trigram index, so "contains" searches stay fast as catalogs grow. The same search
  serves the dashboard and, from M4, AI agents (`CatalogApi.searchProducts`).
- Categories (ADR 0020): `catalog.category` and `catalog.category_field`. A product keeps its category's
  name in `category` (search and the agent tools read it) and points to the category by
  `category_id`. A composite foreign key `(supplier_id, category_id)` lets the database itself refuse
  another supplier's category. `parent_id` works the same way (ADR 0039); searches in a category include those under it.
- Variants (ADR 0040): `product.variant_key` is generated from the supplier, the category and `variant_group`, so grouping
  needs no join and can't mix suppliers. The website's search shows one product per key; assistants get every product.
- Imports fill field values too (ADR 0024): `import_job.field_columns` says which column fills which
  key, and the background run checks each row against its category's template. The preview
  profiles every column of the stored file to suggest a type.
- Field values (ADR 0020): `catalog.product.attributes`, a JSONB object checked by the server
  against the category's template. Exact-match filters use `@>` on a GIN index (`jsonb_path_ops`);
  ranges use `jsonb_path_exists` with bound variables. Hibernate gets these operators from
  `CatalogSqlFunctions`, because only the operator form can use the index. The search text includes
  short string values through the immutable SQL function `catalog.attribute_search_text`, so it is
  always in step, bulk updates included.
- Tenant isolation: `supplier_id` on every tenant table, enforced in every repository query.
  PostgreSQL row-level security can be added later as extra protection (decide in an ADR).

## Background jobs
- Imports, AI cleanup and scheduled work (such as quote expiry) run as background jobs with
  db-scheduler on PostgreSQL. Details in `docs/adr/0003-background-jobs.md`.
- Instances claim work with `SELECT ... FOR UPDATE SKIP LOCKED` (db-scheduler's lock-and-fetch),
  which stays safe with many instances running.
- db-scheduler decides when and where a job runs; each module's own job table (for example
  `catalog.import_job`) holds the status, counts and errors that suppliers see.
- Jobs are idempotent and retry with backoff. Failures are recorded and visible in the dashboard.

## Agent gateway (MCP)
- MCP server built with Spring AI 2.1, Streamable HTTP transport in `STATELESS` mode, at `/mcp`
  (ADR 0009). On by default; `AGENTSHELF_MCP_ENABLED=false` switches it off.
- Auth: the buyer agent sends `Authorization: Bearer <key>`. Keys are 256 random bits, stored as a
  SHA-256 hash, shown to the supplier once, and revocable at once. `/mcp` has its own security chain
  (no session, no cookies, no CSRF) and refuses calls that carry a browser `Origin`.
- Each call has an `AgentPrincipal` (agent and the suppliers it may read). Tools never assume one
  supplier; a buyer's access token opens every listed supplier (M9).
- Rate limit per key (60 a minute, 5,000 a day by default) counted in PostgreSQL with one atomic
  upsert per window, so limits hold across instances (ADR 0010). Over the limit: 429 with
  `Retry-After`.
- Tools (`list_categories`, `search_products`, `get_product`, `get_price`, `check_stock`,
  `request_quote`, `get_quote_status`) are thin adapters over the `catalog`, `media`, `rules` and
  `quotes` public APIs. Prices come only from `PriceCalculator`, and an
  unknown, archived or other supplier's product all answer "Product not found.".
- Field filters use the same check and query as the dashboard (`AttributeFilters`). Distance search
  uses `ST_DWithin` on the GiST index and `ST_Distance` for the order (ADR 0022).
- New agent protocols (ACP, UCP) are added later as new adapters in this module only.
  Core modules don't change.
- Every tool call publishes an `AgentToolCalled` event (refused calls too). `insights` stores it
  on its own thread pool, so storing never slows or fails a call (ADR 0011). The query text is kept
  at most 200 characters, field filters are kept in words, a place only as "near a place",
  and events are deleted after 90 days. The event carries the agent's name
  at the time of the call, so the report keeps showing it after a key is renamed or revoked.

## AI provider
- `enrichment` defines a port (`ProductEnrichmentModel`): submit a batch, then poll it. The
  Claude adapter implements it with the official Anthropic Java SDK, the Message Batches API and
  a cached system prompt. Another provider or a local model can replace it without touching the
  rest of the module. Details in `docs/adr/0006-ai-cleanup.md`.
- The AI's answer must match a JSON schema (structured outputs), and `SuggestionRules` checks
  every value again on the server. Anything invalid is dropped and counted.
- AI never changes a product. It creates `PENDING` suggestions that the supplier approves. Approving
  goes through `CatalogApi.applySuggestedChange`, which changes one field and only if it still
  holds the value the suggestion was made against.
- Token counts and the cost (from configured prices) are stored on every job.
- Flags (possible duplicates, odd prices) come from plain server-side checks when a job ends, not
  from the AI. They are hints and never change a product.
- Off unless `AGENTSHELF_ENRICHMENT_ENABLED=true` and `AGENTSHELF_CLAUDE_KEY` are set. Tests use
  a fake model and never call the API. The `e2e` profile (browser tests) uses a built-in fake model
  instead of Claude.

### The chat (ADR 0034)
- `chat` has its own port (`ChatModel`): one call to the model at a time, streamed. The Claude adapter uses the
  Messages API. `AnswerWriter` runs the loop: at most 5 calls, 10 lookups and 60 seconds for one answer.
  It tries once more when a call fails before a word was written; the SDK's own retries are off.
- The tools only read. The model names products by a number the server gave out (`[p3]`); the server takes these marks
  out of the text and draws the cards from the database, so a made-up product or price can't become a card.
- Limits are counted in PostgreSQL in one statement each. Before a question is answered, the highest cost it can have
  is set aside from the month's budget; the real cost replaces it afterwards.
- `POST /api/v1/chats/questions` answers with server-sent events on the request's own virtual thread. No database
  connection is held meanwhile. If the reader goes away, the answer is still finished and saved.
- Past chats are kept until their owner deletes them. Message text is never logged.
- Visitors have addresses of their own, `/api/v1/visitor/chats`, so a buyer whose session is over is told to log in and
  never becomes a visitor without noticing. A random secret in an HttpOnly cookie names the visitor; we store only its
  hash. What they may see is decided in `agentgateway` (`MarketAudience.VISITOR`), not in the chat.
- Visitors count per browser and per network address, and draw on a day's and a month's budget of their own inside the
  whole one. They take half of an instance's answers at once at most, and nobody more than a few (`AnswerPlaces`, in
  memory because it protects that instance).
- Off unless `AGENTSHELF_CHAT_ENABLED=true`, the marketplace and `AGENTSHELF_CLAUDE_KEY` are set. Tests use fake models.

## Security
- Dashboard login with Spring Security. Use httpOnly, secure session cookies with CSRF
  protection. Never store tokens in localStorage.
- Sessions are stored in PostgreSQL (Spring Session JDBC) so the app stays stateless.
  Details in `docs/adr/0002-authentication.md`.
- Failed logins are limited per email and per client IP, with the counters in PostgreSQL
  (`docs/adr/0016-login-throttling.md`). Sign-up creates the account only when the emailed link
  is opened (`docs/adr/0017-email-verification.md`), and passwords are chosen there (`docs/adr/0030-password-reset.md`); identity publishes `AccountEmailRequested`
  and notifications sends it. The security review is in `docs/security-review.md`.
- Roles: `OWNER` and `STAFF`.
- The API contract is committed at `docs/api/openapi.json` and checked against the code in
  every build (`OpenApiContractIT`).
- Validate every input. Lock CORS to the frontend origin and set security headers.
- Request bodies are limited to 256 KB (`AGENTSHELF_MAX_REQUEST_BODY`): larger ones get `413`
  before anything reads them, and bodies sent without a length are counted while read. File
  uploads (multipart) keep their own limit.
- Secrets come only from the environment. Never log secrets, API keys or personal data.
- CI scans dependencies for known vulnerabilities.

## Observability
- Health: `/actuator/health` with liveness and readiness probes.
- Metrics (Micrometer): HTTP latency, job durations, MCP calls per tool and outcome, AI tokens.
- Tracing: OpenTelemetry, one trace per request and per background job. Trace and request ID are in
  every log line.
- Logs: structured JSON in `prod`, readable text in `local`.
- On a server, a collector sends all of it to one OTLP provider; alert rules are in
  `infra/observability/` (ADR 0026).

## Frontend (Angular)
```text
frontend/src/app/
  core/       auth, HTTP interceptors, error handling, layout
  shared/     reusable UI components (page header, panel, product grid, status chip)
  features/   catalog, review, rules, quotes, insights, website and more (lazy-loaded routes)
  api/        generated OpenAPI client (never edit by hand)
frontend/src/styles.scss, styles/   theme and design tokens (ADR 0019)
```
- Style with `--mat-sys-*` and `--app-*` variables only, and build pages from the shared pieces.
- Everything behind sign-in is lazy-loaded, the signed-in layout included; the first download
  stays under the 450 kB warning budget.
- `features/website` is written as finished HTML when the app is built (ADR 0031). Its code must also run
  without a browser: use `afterNextRender` for anything that needs one. `features/shop` (ADR 0035) is drawn in the browser.
- Standalone components, signals for state, `OnPush` change detection.
- A feature never imports another feature's internals. Shared code goes in `shared/` or `core/`.
- Strict TypeScript with no `any`.
- Choose the UI component library in an ADR during M0.

## Scaling path (only when metrics show the need)
1. Run two or more backend instances behind a load balancer. This works from day one.
2. Add connection pooling (PgBouncer) and a read replica for heavy queries.
3. Add Redis for caching and rate limits if PostgreSQL becomes the bottleneck.
4. Run job workers as a separate deployment of the same code.
5. Extract a module into its own service only when it clearly needs independent scaling.

## Deployment
- Docker images for the backend and the frontend (served by nginx).
- Environments: `local` (Docker Compose), `staging` and `prod`.
- Staging and production each run on one Linux server with Docker Compose (`infra/deploy/`): Caddy
  (HTTPS), frontend, backend, PostgreSQL and a backup job. ADR 0025; server guide in `deployment.md`.
- CI tests the deployment itself (HTTPS, backup, restore, rollback), publishes an image of every
  green commit on `main`, and deploys it to staging. Production is deployed by hand.
- Backups: every 6 hours, encrypted, in storage away from the server, kept 30 days.
