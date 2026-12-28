# 0029: Supplier verification and the admin console

- Status: Accepted
- Date: 2026-12-29

## Context
A public marketplace needs someone to check that a supplier is a real business before buyers see it,
and to act on abuse. That is the first role that works across suppliers, so it is the most
sensitive one in the product.

## Decision
- **Listing states:** `DRAFT` → `IN_REVIEW` → `LISTED`, or back to `DRAFT` with a reason. A supplier can
  take a `LISTED` one down (`UNLISTED`) and put it back without a new review. Staff can set `SUSPENDED`,
  which only staff can lift.
- **Changing the company name, website or registration number of a listed supplier** needs a new review.
  The old version stays public until then. Other changes are public at once.
- **What staff check** is a written checklist: registration number, website and contact email belong to
  the company, and the products are allowed. They see the listing and a sample of its public products.
  They can't see quotes, private fields, imports or agent keys.
- **Changing the name, website, registration number or contact email of a checked listing needs a new
  check.** Until then buyers get the checked ones, so a stolen supplier account can't redirect them.
- **Suspending a supplier** removes it from the marketplace. Its dashboard and its own agent keys keep
  working. **Suspending a buyer** stops its sign-in and its assistants at
  once. Lifting it lets them work again. Quotes already asked for stay with the suppliers.
- **Platform admins are accounts of their own,** not a role on a supplier user, in `identity`:
  - The first one is invited at start-up through `AGENTSHELF_ADMIN_EMAIL`. Admins invite others.
  - Signing in needs the password and a 6-digit code sent by email, valid for 10 minutes and 5 tries.
  - Wrong codes count as failed logins, so asking for new codes gives no extra guesses (ADR 0016).
  - Admin sessions end after 30 minutes without use. Every request checks that the admin is still active,
    so disabling someone works at once.
  - A forgotten password means a new invitation: another admin disables the account and invites it again.
    If the only admin is locked out, see `docs/deployment.md`.
- **Every admin action is logged** with who, what, when and the reason, in a table the app only adds to:
  a database trigger refuses changes.
  Admins can read the log.
- **Reports.** A buyer, or their assistant with the tool `report_listing`, reports a supplier or a product
  with a reason. Reports appear in the console. They never act on their own.
  A buyer has one open report per supplier or product and sends at most 10 a day. Suppliers are not told who
  reported them. Closing a report needs a note, which goes into the log.

## Options considered
- **Manual checks by staff (chosen):** right for the first tens of suppliers.
- **Automatic company checks through a registry service:** faster at scale, but paid, different in every
  country, and another party that receives data. Later, behind a port.
- **An authenticator app or passkeys for admins:** stronger than an emailed code. Passkeys need another
  library. Worth doing when there are more than a few admins.

## Consequences
- Listing depends on staff time. The console shows how long each supplier has waited.
- Emailed codes need working SMTP, as sign-up already does.
