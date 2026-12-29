# Launch checklist: what only the owner can provide

Everything here is a setting or a decision outside the code. The app is built so that each one is
filled in later. Never put a secret in this file or anywhere else in the repository.

| Needed | For | Where it goes |
|---|---|---|
| A Linux server (Ubuntu LTS, 2 CPUs, 4 GB) at any provider | Staging (M8), production (M10) | `docs/deployment.md` |
| Domain name, and DNS access | HTTPS, email links, the public MCP address | `APP_DOMAIN` in the server's `.env` |
| A second domain or bucket address for media | Photos on their own origin (ADR 0021) | `MEDIA_ORIGIN` |
| SMTP service | Sign-up links and quote emails | `SMTP_*`, `EMAIL_FROM` |
| S3-compatible storage: two buckets for photos, one private bucket for backups with keys of its own | Photos, database backups | `MEDIA_S3_*`, `BACKUP_S3_*` |
| A backup key pair; the private key in your password manager, never on the server | Database backups | `BACKUP_AGE_RECIPIENT` (public key) |
| An OpenTelemetry provider, for example a Grafana Cloud account | Metrics, traces, logs, alerts | `TELEMETRY_*`, `docs/deployment.md`, step 5 |
| A heartbeat check, for example healthchecks.io | A warning when backups stop | `BACKUP_HEARTBEAT_URL` |
| GitHub environments `staging` and `production` | Deploys from CI | `docs/deployment.md`, step 4 |
| Claude API key | AI cleanup, chat | `AGENTSHELF_CLAUDE_KEY` |
| A spending limit for that key's workspace in the Claude Console, a little above the chat's budget | Chat (M11): the last safety net | Claude Console |
| An OK to run the 40 questions with the real Claude (under $1), and somebody to read the answers | Chat (M11), before switching it on | `docs/chat-evaluation.md` |
| The decision to open the chat, first to buyers, then to visitors | Chat (M11) | `CHAT_ENABLED`, `CHAT_VISITORS_ENABLED` |
| 3–5 pilot suppliers | M8 "Done when" | – |
| The email address of the first platform admin, one who can invite others | Staff console (M9) | `ADMIN_EMAIL` |
| Which AI assistants buyers may connect (default: Claude and ChatGPT) | Marketplace (M9) | `OAUTH_CLIENT_HOSTS` |
| Lawyer’s review of the terms, supplier agreement and privacy notice, and the facts in `[brackets]` | M9, before launch | `docs/legal/` |
| Company name and contact address | Public website (M10) | `SITE_COMPANY`, `SITE_CONTACT_EMAIL` |
| The approved legal texts at public addresses, and the version of each. **Set them before the first real customer signs up** | Sign-up (M10, ADR 0033) | `SITE_*_URL`, `SITE_*_VERSION` |
| Permission for search engines, in production only | Public website (M10) | `SITE_ROBOTS=all` |
| The price after the pilot | "Price" on the page for suppliers | `features/website/suppliers/suppliers.html` |
| An address for security reports that somebody reads | `/.well-known/security.txt` (M10) | `SITE_SECURITY_EMAIL` |
| Claude (paid plan) and ChatGPT accounts able to add and submit connectors, and a verified identity at OpenAI | M9 check, M10 submission | `docs/connector-submission.md` |
| OpenAI's domain token | ChatGPT submission (M10) | `SITE_OPENAI_CHALLENGE` |
| The recorded demo video | ChatGPT submission, website (M10) | `docs/demo-video.md` |
| "Private vulnerability reporting" switched on in GitHub | `SECURITY.md` | Repository settings, Security |

## To check on the real server
- Open the site over IPv6 and IPv4 and compare the client addresses in the backend's log. If every IPv6
  visitor has the same address, remove the domain's AAAA record or switch on IPv6 in Docker.
- Follow `/for-buyers` as a new buyer with Claude and with ChatGPT. Time it (goal: under 5 minutes) and
  correct any step whose menu changed.
- Run the load test against staging (`docs/load-test.md`).
