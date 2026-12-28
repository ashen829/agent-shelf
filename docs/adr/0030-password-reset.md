# 0030: Passwords chosen behind an emailed link

- Status: Accepted
- Date: 2026-12-29

## Context
The sign-up form asked for the password. Someone could sign up with a stranger's address and a password
of their own; if the stranger opened the emailed link, the account existed and the first person could get
in (security review of M9, slice 9i). There was also no way back in for someone who forgot a password.

## Decision
- **The sign-up form has no password.** The page behind the emailed link asks for it, and that creates the
  account. Only a person who can read the mailbox ever sets a password. The same for suppliers and buyers.
- **"Forgot password"** on both login pages emails a link that works once, for 1 hour. The form always
  answers `202`. It never tells whether the address has an account, and an address without one gets no email.
  Only the newest link works, and a link for a buyer account can't change a supplier account.
- **A new password ends everything the old one could have started,** in one transaction: all sessions and
  the assistants the buyer connected. It also forgets failed logins, so a locked-out owner gets back in at once.
  The person then logs in; the link itself signs nobody in.
- **A second email says that the password was changed,** with the way to change it again.
- **Tokens** are made and stored as in ADR 0017: 32 random bytes, only the hash in the database. All links
  carry them after `#`, which browsers never send to a server, so they can't end up in a log.
- **Limits** are shared with sign-up (ADR 0017): 3 emails per address and 10 attempts per network address in
  15 minutes.
- Suspended buyers get no link, and a new password never lifts a suspension.

## Options considered
- **Keep the password on the form and ask for it again behind the link:** the same safety, more typing.
- **Sign in directly from the reset link:** one step less, but the log in page also proves that the person
  knows the new password and that their password manager saved it.
- **End the supplier's agent keys too:** they belong to the company's integrations, not to a person's
  password, and ending them would stop its agents. The supplier can revoke keys on the Agent access page.

## Consequences
- Staff have no "forgot password". Another admin disables the account and invites the person again
  (ADR 0029).
- Supplier sign-up links sent before this change (`?token=`) stop working. Nothing was in production.
- `password_hash` of waiting sign-ups is empty from now on. The columns can be dropped a release later.
