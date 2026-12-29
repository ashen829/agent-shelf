# 0033: People accept a version of the terms, set per installation

- Status: Accepted
- Date: 2026-12-29

## Context
Before launch, buyers accept the buyer terms and suppliers the supplier agreement. We must be able to show who
accepted which text, and when. The texts are drafts until a lawyer has reviewed them (`docs/legal/`), and they
will change later.

## Decision
- **A text is an address and a version,** both settings: `AGENTSHELF_SITE_BUYER_TERMS_URL` and `_VERSION`, and
  the same for `SUPPLIER_AGREEMENT`. Setting only one of the two stops the start. Without them there is nothing to
  accept, so an unreviewed draft is never shown by accident.
- **Accepting is part of the last sign-up step,** next to the password: a box that isn't ticked for them, and a
  link to the text. The browser sends the version it showed. The server refuses a missing or an older version,
  creates no account, and the emailed link stays usable.
- **`identity.terms_acceptance`** keeps account, version and time. The app only adds rows.
- **A new version asks everybody again** with a notice on every page. Work goes on meanwhile: whether an account
  must stop until it accepts is a legal question, and the answer may differ per change.
- **The privacy notice is linked, not accepted.** It informs people; it isn't an agreement. It is linked where
  we ask for personal data.

## Options considered
- **The texts inside the app:** every correction by the lawyer would need a release.
- **A box on the first form:** no account exists there yet, so there is nobody to store it for.
- **Blocking the app until a new version is accepted:** stops suppliers from answering quotes over a changed comma.

## Consequences
- The owner keeps every published version of the texts. We store the version's name, not the text.
- A text must not change under the same version.
- `GET /api/v1/site` is cached for five minutes. Someone who signs up just after a change is told to reload.
- A buyer who only uses an assistant sees the notice at the next visit to the website.
- Deleting an account by hand must decide what happens to its rows here (a question for the lawyer).
