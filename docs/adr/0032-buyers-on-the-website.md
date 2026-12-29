# 0032: Buyers without an assistant use the marketplace on the website

- Status: Accepted
- Date: 2026-12-29

## Context
People without an AI assistant should be able to search listed suppliers and ask for quotes. The marketplace
tools already decide what a stranger may see, what a buyer may ask for and how often (ADR 0027). A second way in
must not become a way around those rules.

## Decision
- **One set of rules, two ways in.** `/api/v1/buyer/marketplace` lives in `agentgateway` and calls the same
  application services as the MCP tools. Hidden prices, stock, locations and private fields are left out there,
  not in the controller.
- **The limits are shared.** Calls count against the buyer, together with their assistants. A search shows at
  most 10 pages, as for assistants.
- **For suppliers it looks the same.** The quote names "AgentShelf website" as the agent. Opening a product or
  a price counts in insights as "Marketplace buyers", without a name.
- **Only signed-in buyers search** (changed by ADR 0034: visitors can chat, and find suppliers who allow it). The public pages show no products. Copying catalogs needs an account with a
  checked email address, and that account can be suspended.
- **The request (basket) stays in the browser tab,** in `sessionStorage`, tied to the buyer and cleared at
  logout. It holds no prices. The server checks every product, quantity and rule when the request is sent.
- **Sending twice is safe.** The suggested reference stays the same until the request went through, and the same
  reference with the same items returns the same quotes.
- **A search runs when it is sent,** not on every letter, because each one counts against the limit.

## Options considered
- **A public catalog that search engines list:** more visitors, but suppliers agreed to be found by buyers, not
  to be copied by anyone. It needs their consent first.
- **A basket in the database:** it would follow the buyer to other devices, but adds a table, clean-up and
  personal data for something that is usually sent within minutes.

## Consequences
- A new rule in the shared services holds for both ways in; tests cover both.
- A request is lost when the tab is closed.
- The website has no search by distance or custom fields. Assistants do.
- Reports from the website carry the buyer's own words and the reason "other".
