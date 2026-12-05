# 0009: Agent gateway: a stateless MCP server, hashed agent keys, one agent principal per call

- Status: Accepted
- Date: 2026-12-05

## Context
M4 lets AI buying agents read a supplier's catalog. Agents connect to an MCP server, search products
and see prices and stock; they never change data (quotes come in M5). The rules from CLAUDE.md that
shape this: enforce every rule on the server, treat agent input and product text as untrusted data,
keep every query scoped by supplier, keep the backend stateless, and never call an LLM from an MCP
tool.

Two product decisions from earlier: buyers only reach suppliers who gave them a key (per-supplier
keys now), and a shared marketplace connector (one buyer, many suppliers) may come after M4, so the
gateway must not hard-wire "one key, one supplier" into its tools.

## Decision
A new `agentgateway` module with buyer agent keys, a REST API for the dashboard to manage them, and
the MCP server.

**MCP server.** Spring AI 2.1.0's MCP server starter (`spring-ai-starter-mcp-server-webmvc`), at
`/mcp`, protocol `STATELESS`: every call is one POST that any instance can answer. No session is
kept (the server can't push to the client, which we don't need). Only tools are offered. Tools are
thin methods (`@McpTool`) over an application service that validates every input; they return the
result as JSON text plus structured content, and a refused input as a tool error with a message
written for the agent, once.

**Agent keys.** `ash_` plus 32 random bytes (URL-safe Base64, 47 characters). The supplier creates a
key on the Agent access page, sees it once, and can revoke it. Only the SHA-256 hash is stored
(`agentgateway.buyer_agent.key_hash`, unique index), with the first 8 characters kept to tell keys
apart. A fast hash is right for a 256-bit random secret: there is nothing to guess, and the hash is
computed on every call. A well-formed key is looked up by its hash on every call, with no cache, so
a revoked key stops working at once. At most 20 active keys per supplier; revoked keys stay listed.

**Security chain.** `/mcp` has its own chain, ahead of the dashboard's: `Authorization: Bearer
<key>`, no session, no cookie, no CSRF token. A missing, malformed, unknown or revoked key gets a
401 with `WWW-Authenticate: Bearer` and a `ProblemDetail`. A dashboard session cookie does not open
`/mcp`, and an agent key does not open the dashboard API. Calls with an `Origin` header (from a
browser page) are refused unless the origin is listed in `AGENTSHELF_MCP_ALLOWED_ORIGINS`
(default: none; agents are not browsers). Keys are never logged, and the key and hash never leave
`toString` or API responses.

**One principal per call.** The filter builds an `AgentPrincipal(agentId, name, supplierIds)` and
the transport hands it to the tools through the MCP transport context. Today a key opens exactly one
supplier, and tools ask for it with `onlySupplier()`, which fails loudly if there are several. A
marketplace connector later only needs another way to build a principal, plus searching across
`supplierIds` in the application service.

**`search_products`.** Query (required, at most 200 characters, at most 8 words, the catalog's own
rule), optional exact category, page and size (1 to 50). Returns the product's ID, SKU, name,
category, unit, base price, **from price** and whether it is in stock. The from price is the lowest
price the quantity prices reach: `PriceCalculator.fromPrices` takes the price at the largest
quantity, so it follows the same rules as every other price (highest tier reached, never above the
base price, never below the maximum discount). Prices are text with a currency, never floats.
Product text comes from the supplier's imported price list: the tool description tells agents to
treat it as data, and nothing in a result is an instruction from AgentShelf.

**Feature flag.** `AGENTSHELF_MCP_ENABLED` switches the server on and off; keys can be managed in the
dashboard either way. It was off while the server was unfinished and is on by default since rate
limits (ADR 0010) and call logging (ADR 0011) shipped.

**Routing.** nginx (Docker stack) and the dev server proxy pass `/mcp` to the backend, with response
buffering off.

## Options considered
- **Stateful sessions (SSE or session IDs):** needed only for server-to-client messages. They would
  make instances share session state, against the stateless rule.
- **bcrypt or Argon2 for keys:** slow by design, to protect weak passwords. A random 256-bit key
  doesn't need it, and it would cost every call time.
- **OAuth now:** the connectors in claude.ai and some other clients need it. Claude Code, Claude
  Desktop and the API's MCP connector accept a bearer key, which is enough for M4. OAuth can be
  added as another way to build the principal, so it is a later step, not a rewrite.
- **Signed tokens (JWT) instead of stored keys:** revocation would need a deny list anyway, and the
  list of keys is something suppliers want to see.
- **Key in the URL:** ends up in logs and browser history. Header only.
- **Return structured output only:** older clients read only the text. Both are returned.

## Consequences
- Easier: tools stay thin; every rule is in `AgentCatalogService` and the existing modules; a new
  tool is a method and a test.
- Harder: a key is a bearer secret. Lost keys can't be recovered, only replaced. Suppliers must
  keep keys out of repositories and chats.
- Cost: one indexed lookup per call. If load tests (M6) show it matters, add a short cache and
  accept that a revoked key works for the cache's lifetime, or keep the lookup.
- Dependency: Spring AI 2.1.0 brings the MCP Java SDK. It needs victools `jsonschema-generator` 5.x
  (`JacksonSchemaModule`), while the Anthropic SDK asks for 4.38, so the POM pins 5.0.0. The
  cleanup's JSON schema is written by hand, so the SDK's own schema generation isn't used. Revisit
  when either library moves.
- Rate limits per key, "last used" and logging of every tool call came in the last M4 slices
  (ADR 0010, ADR 0011).

## Addendum: product, price and stock tools (slice 2)
- `get_product`, `get_price` and `check_stock` read only active products of the key's supplier.
  An archived product, another supplier's product and a malformed ID all answer "Product not
  found.", so an agent learns nothing about IDs it does not own.
- Prices come only from `PriceCalculator` (quantity prices, then the maximum discount). An agent
  never sends a price. Quantity prices that don't beat the base price are left out.
- `maxPrice` compares with the price for one unit. It uses the existing price index, while a filter
  on the "from price" would need rules data inside the catalog query. A product with a deep
  quantity price can therefore be missed by `maxPrice`. The tool description says so.
- `check_stock` returns the exact quantity in stock, as PRODUCT.md says. `get_product` and search
  show only whether it is in stock. A per-supplier switch to hide the quantity can follow if
  suppliers ask.
