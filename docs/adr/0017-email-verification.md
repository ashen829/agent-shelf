# 0017: Email verification at sign-up

- Status: Accepted
- Date: 2026-12-14

## Context
Sign-up answered `409 An account with this email already exists`, so anyone could find out which
addresses have an account (security review, M6 slice 2a). Accounts also never proved that the
person controls the address they typed.

## Decision
- **Sign-up always answers `202`**, the same for a new and a registered address. The page says
  "check your email".
- **No account until the link is opened.** A new address gets a `pending_signup` row (company,
  currency, password hash, token hash, 24-hour expiry) and an email with
  `${AGENTSHELF_APP_URL}/verify-email?token=…`. `POST /api/v1/auth/verify-email` creates the supplier
  and its owner, signs in and deletes the pending rows. Because nothing exists before the link,
  nobody can pre-register someone else's address with their own password, and login needs no
  "unverified" state.
- **A registered address** gets an email saying it already has an account, with a login link.
  Nothing about the account changes.
- **A new sign-up replaces older ones** for the same address, so only the newest link works. A link
  works once. Invalid, used and expired links all get the same message.
- **Tokens:** 32 random bytes, URL-safe Base64. Only the SHA-256 hash is stored. The raw link exists
  only in the `SignupEmailRequested` event in memory, never in the database or logs (the log email
  adapter writes only the subject). The verify page removes the token from the address bar.
- **Sending:** identity publishes `SignupEmailRequested`; notifications sends it after the commit on
  its own small thread pool. Notifications already depends on identity, so there is no cycle. If
  sending fails it is logged and the person can sign up again for a new link.
- **Abuse limits** (same counter table and 15-minute windows as ADR 0016): 3 sign-up emails per
  address, after which the answer is still `202` but nothing is sent; 10 sign-ups per client IP,
  after which `429` with `Retry-After`.
- Expired pending sign-ups are deleted every hour.

## Consequences
- Production must send real email (`AGENTSHELF_EMAIL=smtp`): with the default `log` adapter nobody can
  finish signing up. The Docker stack now starts Mailpit and sends to it by default.
- Browser tests read the links from Mailpit (a service container in CI, `--profile mail` locally).
- Someone who receives a sign-up email they didn't ask for could still click it and create an
  account under that address with the stranger's password; the email says to ignore it. The
  account would sit on their own address, which they can take over later with a password reset
  (not built yet).
- Existing accounts are unaffected.
