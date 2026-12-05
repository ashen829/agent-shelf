# 0014: Quote emails, expiry, and the quote tools switched on

- Status: Accepted
- Date: 2026-12-05

## Context
Suppliers must hear about new quote requests without watching the dashboard, and a pending quote
that nobody answered must end as `EXPIRED`. The quote tools were behind a flag
(`AGENTSHELF_QUOTES_ENABLED`) until a supplier could answer quotes (ADR 0012); that is now true.

## Decision
- **A digest, not one email per quote.** A db-scheduler job (default every 5 minutes,
  `AGENTSHELF_EMAIL_DIGEST_INTERVAL`) finds pending quotes with `notified_at` empty that are still
  open, groups them by supplier and sends one email to each user of that supplier, listing the
  quotes. A supplier gets at most one email per user per interval, so an agent can't flood an
  inbox. The job is safe with many backend instances: db-scheduler runs it on one.
- **No event table.** The job reads `quotes.quote` through `QuotesApi` and sets `notified_at` only
  after the emails were sent. A failed send leaves the quotes unnotified and the next run retries.
  An email can be sent twice if the app stops between sending and marking: accepted, it is only a
  notification. Quotes that existed before this change are marked as notified by the migration.
- **No domain events yet.** `QuoteRequested`, `QuoteApproved` and `QuoteRejected` stay unwritten:
  nothing needs them. Insights (M6) reads quotes through `QuotesApi`. ARCHITECTURE.md says so.
- **The email says nothing an agent wrote.** It has the supplier's name, the name the supplier gave
  the agent key, totals, line counts and a link to the Quotes page. Notes, `buyerRef` and areas are
  left out, so an agent can't put text, links or instructions into a supplier's mail. Names are
  stripped of control characters.
- **`notifications` module with an `EmailSender` port.** Adapters: `log` (the default: writes a log
  line, sends nothing) and `smtp` (`AGENTSHELF_EMAIL=smtp` with `SPRING_MAIL_*`, from
  `AGENTSHELF_EMAIL_FROM`, links from `AGENTSHELF_APP_URL`). Sending runs in the job, never in a
  request. The mail health check is off: a down SMTP server must not make the app unhealthy.
- **New dependency:** `spring-boot-starter-mail` (approved). For trying mail locally, Docker Compose
  has an optional Mailpit container under the `mail` profile. It is not used in production.
- **Expiry job.** An hourly task stores `EXPIRED` on pending quotes past `expires_at`, in one update
  that also bumps the version, so a supplier who has the quote open gets a conflict instead of
  overwriting it. Reads already treated such quotes as expired (ADR 0012), so nothing changes for
  agents or the inbox.
- **The flag is removed.** The quote tools exist whenever the MCP server is on.
- Every user of a supplier gets the email. There is no opt-out yet.

## Consequences
- A supplier hears about new quotes within minutes, and an agent can't turn that into spam or
  injected text.
- Nothing is lost when mail is down: the quotes are announced when it is back.
- With the default `log` adapter nothing is sent until an operator sets up SMTP.
- Digests are a simple poll. If notifications grow (more kinds, per-user settings), an outbox table
  becomes worth its cost; this ADR can then be replaced.
