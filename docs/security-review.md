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
