# Launch checklist: what only the owner can provide

Everything here is a setting or a decision outside the code. The app is built so that each one is
filled in later. Never put a secret in this file or anywhere else in the repository.

| Needed | For | Where it goes |
|---|---|---|
| Hosting account | Staging (M8), production (M10) | Chosen in the hosting ADR (M8) |
| Domain name, and DNS access | HTTPS, email links, the public MCP address | `AGENTSHELF_APP_URL` |
| A second domain or bucket address for media | Photos on their own origin (ADR 0021) | `AGENTSHELF_MEDIA_PUBLIC_URL` |
| SMTP service | Sign-up links and quote emails | `SPRING_MAIL_*`, `AGENTSHELF_EMAIL_FROM` |
| S3-compatible storage and its keys | Photos, database backups | `AGENTSHELF_MEDIA_S3_*` |
| Claude API key | AI cleanup | `AGENTSHELF_CLAUDE_KEY` |
| 3–5 pilot suppliers | M8 "Done when" | – |
| Lawyer's review of the terms, supplier agreement and privacy notice | M9, before launch | – |
| Claude and ChatGPT accounts able to add and submit connectors | M9 check, M10 submission | – |
