# 0028: Buyer accounts and OAuth sign-in for AI assistants

- Status: Accepted
- Date: 2026-12-29

## Context
Claude, ChatGPT and other assistants connect to a public MCP server with OAuth, as the MCP
authorization specification (version 2026-07-28) describes. The buyer signs in on our site and allows
the assistant to act for them. We need buyer accounts and an authorization server.

## Decision
**Buyer accounts**
- `identity` owns them, in a table of their own: company, contact name, country, email, password.
  Sign-up is by email link, with the limits of ADR 0016 and 0017. The password is chosen behind the link,
  and a new password ends every connection (ADR 0030).
- A buyer and a supplier user are different principals. Endpoints are closed by default: `/api/v1/buyer/**`
  needs a buyer, `/api/v1/admin/**` a platform admin, everything else a supplier user. One email may have
  both a buyer and a supplier account.

**Authorization server**
- Spring Security's authorization server, in a new module `connect`. It has authorization codes,
  PKCE and token endpoints that are maintained and reviewed by many. We add what it lacks:
  - **Client ID Metadata Documents:** the client's ID is the address of a JSON file about it. We fetch it
    only from hosts on an allow list (`AGENTSHELF_OAUTH_CLIENT_HOSTS`, by default `claude.ai` and
    `chatgpt.com`), over HTTPS, with no redirects, a 3 second and 20 KB limit, and keep it for a day.
    If it can't be fetched again, the old one is used for up to 30 days. One network address can make
    us fetch 20 documents in 10 minutes. A client that only signs in with a secret or key is refused.
  - **`resource`:** must be our `/mcp` address. Anything else is refused.
  - **`iss`** in every authorization response, error responses too (RFC 9207).
  - **Protected resource metadata** (RFC 9728), and a `401` that points to it.
  - **Refresh tokens for public clients,** replaced at each use. Using an old one ends the connection,
    except in the first 30 seconds: assistants sometimes send one refresh twice at once.
- **No dynamic registration.** The specification has deprecated it, both assistants support metadata
  documents, and it would let anyone create clients.
- **Only the authorization code grant with PKCE S256.** No client secrets, no implicit or password
  grants.
- **Redirect addresses** must match the client's document exactly. Only the port may differ, and only
  for `localhost` and `127.0.0.1` (needed by Claude Code).
- **Tokens are random values, not JWTs.** Only their SHA-256 hashes are stored. Every call looks the token
  up, so ending a connection or suspending a buyer works at once, and there is no signing key to
  keep. Codes last 1 minute, access tokens 1 hour, refresh tokens 30 days.
- **Scopes:** `catalog.read` (search, products, prices) and `quotes.write` (ask for quotes and see their
  status). `offline_access` is accepted too, because ChatGPT asks for it to stay connected; it is no permission of
  its own, and every connection gets a refresh token anyway. A tool without its scope answers with the scope it needs.
- **The buyer always confirms.** The page names the assistant, the host it returns to and what it may do,
  and warns when the assistant runs on the buyer's own computer. Nothing is remembered.
- **Connected assistants page:** the buyer sees and ends each connection.

## Options considered
- **Spring Security's authorization server (chosen):** a standard library in our stack.
- **Keycloak or a hosted provider (Auth0, WorkOS):** more features, but another service to run or pay
  for, and buyer data would leave the app.
- **JWT access tokens:** no lookup per call, but they stay valid after being revoked, and we already
  read the database on every call for the rate limit.
- **Any host for client documents:** more clients could connect, but it means fetching addresses
  strangers choose and showing names they write. The list can grow by a setting.

## Consequences
- A new assistant works after its host is added to the setting.
- We follow a specification that is still changing. The tests cover the parts Claude and ChatGPT
  document, but only a public staging address can prove it with the real assistants.
- New dependency: `spring-security-oauth2-authorization-server`, without its Spring Boot starter, which
  would add a signing key and endpoints we don't use. Only the authorize, token, revoke and metadata
  addresses are open.
- The library holds one use of a code or refresh token in memory. That isn't enough with several
  servers, so each step is also saved with a version check in the database.
- A buyer keeps at most 20 connections; the ones unused for longest end first.
