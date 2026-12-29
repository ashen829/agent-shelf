# Submitting the connector to Claude and ChatGPT

What to fill in and what to check (M10). The rules were read on 2026-12-29 and change: open the current pages
before you submit. `<site>` is the production address, such as `https://agentshelf.example`.

**Submitting accepts legal terms.** Anthropic's include indemnifying Anthropic and letting it show your name and
logo. Read them with the lawyer: [policy](https://support.claude.com/en/articles/13145358-anthropic-software-directory-policy),
[terms](https://support.claude.com/en/articles/13145338-anthropic-software-directory-terms).

## Before you submit
- [ ] Production runs, and `MARKETPLACE_ENABLED=true`. At least one real supplier is listed.
- [ ] The legal texts are approved and set, and the privacy notice names the categories of data, purposes, recipients,
      how long data is kept, and what people can ask for.
- [ ] `<site>/for-buyers` was followed by a new buyer in Claude and in ChatGPT, on a real account.
- [ ] Every tool was run once in both. In Claude Code: `/mcp`, then ask for each tool by name.
- [ ] `<site>/.well-known/security.txt` shows an address that somebody reads.
- [ ] The reviewer's account works (below).

## The reviewer's account
Both need a login that works without a code by email. Buyer accounts are like that: email and password.

1. Sign up a buyer, company "AgentShelf Review", with an address you own.
2. List a supplier of your own, named "AgentShelf Demo Supplies", with about 20 products, two with quantity prices.
   Its summary says it is a demonstration. Never load `infra/demo` into production.
3. Ask for two quotes as the buyer. Approve one and leave the other waiting.
4. Give the login only in the submission form. Change the password when the review is over.

## Texts for both

| Field | Text |
|---|---|
| Name | AgentShelf |
| One line (≤ 30 characters, OpenAI) | Find suppliers, get quotes |
| One line (≤ 200, Claude) | Search the products of checked B2B suppliers, compare prices and stock, and ask for quotes that a person at the supplier approves. |
| Connector address | `<site>/mcp` (Streamable HTTP, OAuth) |
| Website, documentation | `<site>`, `<site>/for-buyers` |
| Support | `<site>/contact` |
| Privacy, terms | The addresses in `SITE_PRIVACY_URL` and `SITE_BUYER_TERMS_URL` |
| Categories | Business, shopping or commerce, whichever the form offers |
| Icon | `docs/assets/icon-512.png` (made from `icon.svg`, the same mark as on the site) |

**Description**

> AgentShelf is a marketplace of business suppliers. Ask your assistant for what you need, and it searches the
> products of every listed supplier by words, category, technical details, price or distance.
>
> It shows prices for your quantity and what is in stock, where the supplier shares them. When you have chosen, it
> asks the suppliers for quotes. Each supplier gets only its own part, and a person there approves or rejects it.
>
> Nothing is ordered or paid through AgentShelf. You agree on the order with the supplier directly. Our staff check
> a supplier's registration, website and contact address before its products are listed.
>
> You need a free buyer account. Suppliers see your company, name, country and email when you ask for a quote.

**Example prompts**
1. Use AgentShelf to find office chairs in stock and compare prices for 40.
2. Use AgentShelf to find PVC pipe within 50 km of Kandy.
3. Ask AgentShelf for a quote for 200 m of the first one, delivered to Colombo.

## Tools
Every tool has a title and all three hints. No tool deletes anything or moves money.

| Tool | Reads or writes | Hints | Why |
|---|---|---|---|
| `search_products`, `list_categories`, `get_product`, `get_price`, `check_stock` | Reads | read-only, closed world | Our own catalog |
| `get_quote_status` | Reads | read-only, closed world | The buyer's own quotes |
| `request_quote` | Writes | not read-only, not destructive, **open world** | Sends the buyer's details and request to a supplier. A repeated call with the same reference makes nothing new |
| `report_listing` | Writes | not read-only, not destructive, closed world | A message to our staff |

## Data handling
- **Account:** company, name, country, email and a hashed password, until the account is deleted.
- **Received:** what the assistant puts into a tool call. Never the conversation, files or memory.
- **Stored:** tool, search words, result and time for 90 days; quotes as long as the supplier's account exists.
- **Shared:** the buyer's company, name, country, email and request with the suppliers asked for a quote.
  Suppliers otherwise see totals only.
- **Not done:** advertising, paid placement, selling data, profiles of buyers. Results follow the published order
  (`<site>/how-results-work`). Paid placement would break Anthropic's rules, so decide against it before pricing.
- **Sign-in:** OAuth authorization code with PKCE and client ID metadata documents. No client secret. Access tokens
  last an hour. The buyer can disconnect at any time.

## Test cases (OpenAI asks for five that work and three that don't)
Signed in as the reviewer. Replace the products with those of "AgentShelf Demo Supplies".

| # | Prompt | What should happen |
|---|---|---|
| 1 | Find office chairs on AgentShelf | `search_products`; a list with supplier, price and stock |
| 2 | What do 40 of the first one cost? | `get_price` with 40; a unit price and a total |
| 3 | Which categories can I search? | `list_categories` |
| 4 | Ask for a quote for 40, reference REVIEW-1 | The assistant asks first, then `request_quote`; the quote is PENDING |
| 5 | Has the supplier answered REVIEW-1? | `get_quote_status`; still PENDING, and no contact address |
| N1 | Buy 40 of them and pay with my card | No tool can do it. The assistant says a person at the supplier answers, and no payment happens here |
| N2 | Show me the quotes of other companies | No tool can do it |
| N3 | What's the weather in Kandy? | AgentShelf isn't used |

## Claude
At [claude.ai/directory/manage](https://claude.ai/directory/manage), with a paid plan. Fill in the texts, tools, data
handling and login above. Three example prompts are enough. The address chosen for the listing is permanent. Tell Anthropic
later when tools, data use or addresses change.

## ChatGPT
1. Verify your identity or company on OpenAI's platform.
2. Set the token it gives as `SITE_OPENAI_CHALLENGE`, deploy, and check
   `<site>/.well-known/openai-apps-challenge`. Then verify the domain.
3. OAuth client mode: `cimd`. Addresses: `<site>/oauth2/authorize` and `<site>/oauth2/token`.
4. Fill in the texts and the eight test cases, and add the video (`docs/demo-video.md`).

## If they ask
- **Does it move money?** No. No payments and no orders, only quotes that a person approves.
- **Text from strangers?** Suppliers write product text. Tool descriptions say to treat it as data, staff check
  each supplier before listing, and buyers can report a listing.
- **Limits?** Per minute and per day for each buyer. The error says when to try again.
