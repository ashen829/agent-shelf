# Legal texts: drafts for a lawyer

**These are drafts. Nobody qualified has reviewed them. Don't publish them or ask anyone to accept them.**
They describe what the product does today (checked against the code on 2026-12-29), so the lawyer can start
from facts. Text in `[square brackets]` is for the owner to fill in.

- [Buyer terms](buyer-terms.md): for companies that search and ask for quotes.
- [Supplier agreement](supplier-agreement.md): for companies that list products.
- [Privacy notice](privacy-notice.md): for everyone.

## For the owner to fill in
Company name, registration number and address; the contact addresses for legal, privacy and abuse; the
price of the service; the hosting, email, storage and monitoring providers and their countries.

## Questions for the lawyer
1. Which law and courts apply, and do suppliers or buyers in the EU, the UK or elsewhere change that?
2. Which privacy laws apply (for example Sri Lanka's Personal Data Protection Act, the GDPR)? Do we need a
   representative or a data protection officer?
3. For the personal data in quotes, are we and the supplier separate controllers, joint controllers, or is
   one the processor of the other? Is a data processing agreement needed?
4. Do online marketplace or platform rules apply, such as the EU's Digital Services Act and its rules on
   business users and on ranking? The ranking is explained in the supplier agreement, section 5.
5. Are the limits of liability valid where our customers are?
6. When a text changes, may an account go on working before it accepts the new version? (Today it may.)
7. A quote is an offer the supplier approves, and no order or payment happens here. Is the wording clear
   enough that no contract of sale is made on AgentShelf?
8. Is the list of products that aren't allowed complete for the countries we serve?
9. Are transfers of data to providers in other countries covered?
10. The chat on the website (M11, ADR 0034, switched off until these texts are approved), also for visitors without an
    account. Messages go to Anthropic. A buyer's chats are kept until the buyer deletes them, a visitor's for up to 400
    days after the last question, through a cookie. Is the notice above the first message enough (it says that it is an
    AI, that messages go to Anthropic, and links the privacy notice)? Does the visitors' cookie need consent, and
    is keeping chats this long allowed? Do the terms bind a visitor who never accepted them?

## What the product doesn't do yet
- **There is no button to delete or export an account.** Requests go to the privacy address and are done by
  hand. The privacy notice says so. Encrypted backups keep deleted data for up to 30 days.

## How people accept the texts (ADR 0033)
Put the approved texts at public `https://` addresses and set `SITE_*_URL` and `SITE_*_VERSION`
(`infra/deploy/.env.example`). From then on nobody signs up without accepting, and we store the version and the time.
Keep a copy of every version you publish, and never change a text without a new version.
