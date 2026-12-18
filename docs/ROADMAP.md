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

## M6: Insights, hardening and launch
Scope:
- Insights dashboard: top searches, searches with no results, quotes per agent, approval rate
  (done: slice 1, ADR 0015)
- Security review and a load test of the MCP tools (done: security review in slice 2a; load
  test in slice 3, ADR 0018, `docs/load-test.md`: p95 8.8 ms at 50 searches per second)
- Deployment to staging and production
- Demo data (a fake wholesaler with about 500 messy products) and a 60-second demo video
- UI redesign before launch (ADR 0019), in four slices: foundation and dashboard (slice 4a, done),
  catalog pages with import warnings and the quantity price floor (slice 4b, done), quotes,
  rules, agent access, insights and AI suggestions (slice 4c, done), sign-up/login, a faster first
  load and accessibility checks on every page (slice 4d, done)

Done when:
- The app runs in production.
- ~~Search handles 50 requests per second with p95 latency under 300 ms.~~ Met locally (slice 3);
  confirm against staging.
- The demo video is recorded.

## Follow-ups from M0 (planned, not forgotten)
- ~~Throttle failed dashboard logins~~ (issue #8): done in M6 slice 2a, ADR 0016.
- ~~Email verification, so sign-up stops revealing registered emails~~: done in M6 slice 2b
  (ADR 0017).
- ~~Self-host the Roboto and Material Symbols fonts~~: done in M6 slice 2a (ADR 0004).
- OpenTelemetry tracing (request IDs and JSON logs are in place; add tracing with deployment, M6).

## Later (not now)
ERP connectors (Odoo, SAP), ACP and UCP adapters, payments (AP2), semantic search,
multi-language support, a public discovery feed, a marketplace across suppliers.
