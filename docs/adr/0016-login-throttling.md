# 0016: Login throttling in PostgreSQL

- Status: Accepted
- Date: 2026-12-05

## Context
`POST /api/v1/auth/login` had no limit on failed attempts, so an attacker could try many passwords
for one email (issue #8). Like the agent limits (ADR 0010), the limit must hold with several backend
instances, so no state may live in memory.

## Decision
- **Two counters, per 15-minute fixed window:** failed logins per email (default 5) and per client IP
  (default 20). Settings: `AGENTSHELF_LOGIN_MAX_FAILURES_PER_EMAIL` and `..._PER_IP`.
- **Stored in PostgreSQL** (`identity.login_attempt_window`, one atomic upsert per failure), the same
  approach as `agent_rate_window`. Keys are SHA-256 hashes, so the table holds no email or IP address.
  An hourly db-scheduler job deletes windows that are over.
- **Over the limit:** `429` with a `ProblemDetail` and `Retry-After`. The password is not checked at
  all, so a correct password cannot be told from a wrong one while blocked. The login page shows
  "Try again in N minutes".
- **The 401 message stays generic.** An unknown email is counted and limited exactly like a known one,
  so the limit does not reveal which emails exist.
- **A successful login clears the email's failures.** The IP's stay: they describe the client.
- **Client IP:** `server.forward-headers-strategy: native`, so Tomcat reads `X-Forwarded-For` only from
  private-network proxies (its default) and takes the address nginx appended. A client cannot
  choose its own address by sending the header.
- **Observability:** a `agentshelf.login.throttled` Micrometer counter and a warning log with the IP.
- **Fixed windows:** at a window boundary a client can make up to twice the limit. Acceptable for
  slowing down guessing (same trade-off as ADR 0010).

## Consequences
- Someone who knows an email can block its logins for up to 15 minutes. The per-IP limit keeps one
  client from doing that to many emails. A lockout email or CAPTCHA could come later.
- If hosting puts another proxy in front of nginx, the real client address must be passed on, or all
  users look like one IP (see `docs/security-review.md`).
- The browser tests lift the per-IP limit (`e2e` profile) because they all come from one address;
  the per-email limit is tested in the browser as well as in integration tests.
