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
- No password reset and no two-factor sign-in yet. Both are product features, not defects, and are
  listed as later work.

## Not covered
No penetration test, no review of the hosting setup (it does not exist yet), and no new test of
prompt-injection against the live Claude model (that was checked against the real API in M2).
