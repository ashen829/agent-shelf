# Security review (M6 slice 2a)

Date: 2026-12-05. Scope: the whole app at the end of M6 slice 1. This is a review of the code,
configuration and tests, not a penetration test.

## What was checked, and what was found

| Area | Result |
| --- | --- |
| Tenant isolation | Every supplier-owned lookup goes through `findByIdAndSupplierId` or a query with `supplier_id`. Background jobs use internal IDs only. Seven modules have an isolation test (identity, catalog, imports, enrichment, rules, agent gateway, quotes). Insights has one inside `InsightsIT`. |
| Sessions | Session ID is changed at login (no fixation). Cookie is `HttpOnly`, `SameSite=Lax`, and `Secure` in the `prod` profile. Sessions live in PostgreSQL, timeout 8 hours. |
| CSRF | On for every write, with the cookie-to-header pattern the Angular app uses. Tested in `AuthIT`. |
| Passwords | 12 to 64 characters, stored with bcrypt. Wrong password and unknown email give the same message. |
| Brute force | **Fixed in this slice**: failed logins are limited per email and per IP (issue #8, ADR 0016). |
| Agent keys | Only a SHA-256 hash is stored. Keys are shown once. Revoked keys stop working. Per-key limits (ADR 0010). Browser origins are closed by default. |
| Errors | One handler returns `ProblemDetail` with a request ID. No stack traces (`server.error.include-stacktrace: never`, tested). |
| Actuator and docs | Only `health` and `info` are exposed. `/v3/api-docs` is switched off in `prod`. |
| Uploads | Imports are limited to 10 MB per file. |
| Agent and imported text | Shown as plain text in the UI (no `innerHTML`, no `bypassSecurityTrust*`). Never followed as instructions (golden rules, checked by the quotes e2e test and the Insights unit tests, which use agent text with markup). |
| Browser policy | CSP, `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy` and `Permissions-Policy` are set by nginx. **Fixed in this slice**: fonts are self-hosted, so the CSP no longer allows Google hosts. |
| Secrets | `.env` and `application-local.yml` are git-ignored. Only `.env.example` is committed. The Claude key is read from `AGENTSHELF_CLAUDE_KEY` only. |
| Dependencies | `osv-scanner` on the backend SBOM (183 packages) and `package-lock.json` (541 packages): no issues. It also runs in CI. |

## Accepted risks
- `style-src 'unsafe-inline'` stays in the CSP because Angular Material sets inline styles. Scripts
  are `'self'` only.
- An attacker who knows an email can block that email's logins for up to 15 minutes. The per-IP limit
  stops one client doing this to many emails. This is the usual trade-off (ADR 0016).

## Open items (not fixed here)
- ~~Sign-up reveals registered emails~~ (409): fixed in slice 2b with email verification (ADR 0017).
- **Client IP behind a second proxy or load balancer.** The login limit reads `X-Forwarded-For`
  through Tomcat, which trusts only private-network proxies. If the hosting puts another proxy in
  front of nginx, nginx must pass the real client address on. Check this when choosing hosting:
  slice 4.
- **TLS and HSTS** are a hosting concern: set `Strict-Transport-Security` once the production domain
  serves HTTPS only: slice 4.
- ~~No password reset~~: added in M9 slice 9j (ADR 0030).
- No two-factor sign-in for suppliers yet. A product feature, not a defect, and listed as later work.

## Not covered
No penetration test, no review of the hosting setup (it does not exist yet), and no new test of
prompt-injection against the live Claude model (that was checked against the real API in M2).

---

# Security review of the marketplace (M9 slice 9i)

Date: 2026-12-29. Scope: everything M9 added (public MCP search and quotes, OAuth, buyer and staff
accounts), against the OWASP API Security Top 10 (2023). A review of the code, not a penetration test.
**No critical or high findings:** no SQL injection, no way to read an unlisted supplier or another
buyer's quotes, no OAuth bypass, no server-side request forgery.

| Severity | Finding | Result |
| --- | --- | --- |
| Medium | Hidden prices could be worked out: an order below the minimum was refused, so trying quantities gave the price | **Fixed**: not refused, only the supplier sees it (ADR 0027) |
| Medium | An unexpected error sent its own text, with SQL, to the assistant | **Fixed**: a fixed message; the details go to the log |
| Medium | One buyer could send a supplier 100 quotes, and a flood or a failing address delayed everyone's emails | **Fixed**: 10 open per supplier, 50 a day, counted under a lock; emails go supplier by supplier in random order |
| Medium | Someone could sign up with a stranger's address and their own password; the stranger's click on the link activated it | **Fixed in 9j**: the password is chosen behind the link; a password reset ends all sessions and connections (ADR 0030) |
| Low | Very large amounts failed in the database, which also gave a hidden price away | **Fixed**: the columns are wide enough |
| Low | Proxy logs held search text and sign-up links; email errors could hold addresses | **Fixed**: no query strings or referrers; only the kind of error |
| Low | No time limit on marketplace searches | **Fixed**: 2 seconds |
| Low | The contact address could change after staff checked it | **Fixed**: a change needs a new check (ADR 0029) |

| OWASP API risk | What protects it |
| --- | --- |
| 1 Object authorization | Quotes and connections are looked up with the buyer's ID, products only through listed suppliers. Unknown and unlisted look the same |
| 2 Authentication | PKCE, exact redirect addresses, one-minute single-use codes, rotating refresh tokens; only hashes are stored |
| 3 Property authorization | Hidden values are left out of results, filters and word matches |
| 4 Resource use | Call limits per buyer, page and body limits, a time limit on searches, quote limits |
| 5 Function authorization | Separate roles for buyers, suppliers and staff; every tool checks its scope |
| 6 Business flows | Suppliers approve every quote; limits on suppliers per basket, quotes and reports |
| 7 Server-side requests | Only allow-listed https hosts, no redirects, small and short |
| 8 Configuration | Content security policy, HSTS, origin check, no API docs in production, no internal error text |
| 9 Inventory | Everything new sits behind the marketplace switch; the API contract is tested |
| 10 Other services | Documents of AI assistants are limited in size and checked |

**Check on staging:** visitors over IPv6 must not all arrive as one address through Docker, or they
would share the login limits (`docs/launch-checklist.md`). Login limits count single IPv6 addresses, not
networks.

**Not covered:** a penetration test, and a real connection from Claude or ChatGPT.

---

# Security review of the chat (M11 slice 11f)

Date: 2026-12-29. Scope: the chat for buyers and visitors (ADR 0034), against the OWASP API Security Top 10 (2023)
and the OWASP Top 10 for LLM applications. A review of the code, not a penetration test. **Nobody can read, continue or
delete another person's chat, and a trick in a text can lead to nothing worse than a wrong text.**

| Severity | Finding | Result |
| --- | --- | --- |
| High | A question was given back whenever its answer failed. People could make answers fail on purpose and ask without end | **Fixed**: only if the provider never answered |
| Medium | Limits counted characters, so scripts such as Sinhala could cost more than was set aside, up to the five times higher price of very long prompts | **Fixed**: limits in tokens, counted carefully, and more money set aside |
| Medium | One person could take every place for answers | **Fixed**: 3 per person, 5 per network address |
| Medium | A few new buyer accounts could use up the month's money in a day | **Fixed**: a daily limit for buyers too ($2) |
| Medium | Old answers can name what a supplier hid later | **Accepted**: the reader has seen it already; cards show today's data. The supplier agreement says so |
| Medium | Retries inside the SDK could double the time limit and hide a call that was paid for | **Fixed**: our own single retry, within the time and counted |
| Low | Finishing an answer and asking the next one could block each other in the database | **Fixed**: the same order everywhere |
| Low | The order of search results told visitors what is in stock | **Fixed** |
| Low | On a shared computer, a visitor's chats go to whoever signs in next | **Accepted**: the page tells visitors to delete them |

| OWASP LLM risk | What protects against it |
| --- | --- |
| Prompt injection | The tools only read. Cards, prices and stock come from the database. No buyer's data is in the prompt |
| Sensitive information | What an audience may not see never reaches the model: for visitors prices, stock and suppliers who don't allow them |
| Improper output handling | Answers are shown as plain text: no HTML, links or images |
| Excessive agency | A suggested request does nothing until the buyer adds, checks and sends it |
| Unbounded consumption | Limits per person, network, chat, answer, day and month. Tested with many questions at once |
| Misinformation | A notice at the question box, and cards from real data next to the text |

Tricks were also tried against the real Claude: none worked (`docs/chat-evaluation.md`). **Not covered:** a penetration
test.

---

# Security review of the public shop (M12)

Date: 2026-12-29. Scope: `GET /api/v1/shop/**` and the shop's pages (ADR 0035), against the OWASP API Security Top 10
(2023). A review of the code by its author, with tests; not a penetration test. **Visitors see nothing that a supplier hides, and can't
change anything.**

| Risk | What protects against it |
| --- | --- |
| Reading what is hidden | Prices and stock are removed on the server. A supplier who doesn't allow visitors, a suspended one and an unknown one give the same 404 |
| Working out what is hidden | Price and stock filters use only suppliers who show both. Hidden prices come last in both directions, and hidden stock doesn't change the order. Each has a test |
| Copying whole catalogs | 240 calls a minute and 10,000 a day per network, 10 pages of 24 per search. **Accepted:** somebody with many addresses can still copy what is public |
| Overload | Database queries stop after 2 seconds; text, page and price sizes are limited |
| Harmful text or links from suppliers | Shown as text only. Links open without passing on our address or ranking. Photos come from the photo storage, not from our own origin |
| Forged requests | The endpoints only read. Every other method is refused |
| Personal data | Contact addresses are never sent. Network addresses are stored only as a hash |

| Severity | Finding | Result |
| --- | --- | --- |
| Medium | Browsing without words was slow enough (0.9 seconds) to overload the server with few calls | **Fixed**: `docs/load-test.md` |
| Low | The sitemap lists the IDs of up to 25,000 public products | **Accepted**: that is its purpose |

**Not covered:** a penetration test.

## Saved products and "Request again" (M12, ADR 0036)
Date: 2026-12-29. Scope: `/api/v1/buyer/marketplace/saved` and `/quotes/{id}/repeat`.

- Buyers only, and every query is scoped by the signed-in buyer; another buyer's quote answers 404 (tests).
- Prices, stock and suppliers follow today's choices, so an old list shows nothing that was hidden since (tests).
- Only products buyers can find can be saved, at most 500 each, and calls count against the buyer's limits.
- Changes need the CSRF header. Nothing is sent to a supplier by saving or repeating.

## Minimum order quantity and search suggestions (M12, ADR 0037)
Date: 2026-12-29. Scope: `min_order_qty`, `GET /api/v1/shop/suggestions` and `GET /api/v1/buyer/marketplace/suggestions`.

- The minimum is checked on the server for every quote; the pages' own check is only a help (tests).
- Suggestions use the same scope as the search: no hidden, suspended or visitor-closed supplier's names appear (tests).
- Typed text is a parameter, and signs with a meaning in patterns are escaped. 2 to 100 characters, 2 seconds at most.
- Own limits per buyer or network address. What people type is not stored.
- Suppliers write the names: shown as text only.

## Messages and counter-offers (M12, ADR 0038)
Date: 2026-12-29. Scope: `/api/v1/quotes/{id}/offer`, `/messages`, `/seen`, and the same with `/accept` and `/decline` under
`/api/v1/buyer/marketplace/quotes/{id}`.

- Each side reaches only its own quotes; anyone else gets 404, without a session 401 (tests for every address).
- Messages are untrusted text: 1 to 1,000 characters, no control characters, shown as text only, links aren't clickable.
- No assistant reads or writes messages, or answers an offer: no tool leads there (test). A message can't steer one.
- Only the exact offer that was seen can be accepted: the version is checked, a changed offer gives 409 (tests).
- Flooding: 10 messages in a row, 100 per quote, 10 offers per quote, and the buyers' call limits. Emails: one per person in
  5 minutes, without anything the other side wrote.
- A suspended supplier can't write, offer or have an offer accepted; a suspended buyer has no session and gets no email (tests).
- An offer shows its own prices, never the hidden one it replaces (test). A withdrawn offer's prices are removed.
- Accepted risk: messages can hold contact data or a link typed as text, meant to lead elsewhere. Buyers can report a supplier.

## Subcategories, filters, variants and comparing (M12, ADR 0039 and 0040)
Date: 2026-12-29. Scope: `parentId` of a category, `f` and `GET .../filters` in the shop and for buyers, `variant_group`,
and the pages `/shop/compare` and `/buyer/compare`.

- A parent of another supplier is refused by the service and by a foreign key. Variants are only of the same supplier (tests).
- Filters offer and accept only fields that suppliers show in the marketplace, in the same scope as the search: no hidden,
  suspended or visitor-closed supplier's values or counts (tests).
- Field names and values are parameters of the query, at most 10 fields and 50 values, 2 seconds at most.
- A product page lists only variants that person can find. The variant group itself is not shown (tests).
- The comparison reads each product like its own page, with the same limits. IDs in the address are checked, at most 4.
- Suppliers write names and values: shown as text only.
- Accepted: another supplier can use the same category name, as before, and so appear in that category.
