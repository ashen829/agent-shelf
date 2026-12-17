# 0018: Load testing with k6 in Docker

- Status: Accepted
- Date: 2026-12-17

## Context
M6 is done when `search_products` handles 50 calls per second with p95 latency under 300 ms. We
need a repeatable way to measure that now on a laptop and later against staging, without adding a
heavy dependency to the backend build. Every MCP call also goes through the per-key rate limiter
(ADR 0010), which allows 60 calls a minute per key by default.

## Decision
- **k6, run from its pinned Docker image** (`grafana/k6:2.4.0`). Scenarios are small JavaScript
  files in `infra/loadtest/`. Nothing is added to `pom.xml` or `package.json`, and nothing needs
  installing but Docker. Gatling was the alternative: Java, but a large Maven plugin and dependency
  tree for a tool that runs a few times per milestone.
- **Plain HTTP, no MCP client library:** the transport is stateless, so one `tools/call` JSON-RPC
  `POST /mcp` is one call. That is what we want to measure.
- **Against the one-command Docker stack, with the backend capped** at 2 CPUs and 1 GB by a Compose
  add-on file (`infra/loadtest/compose.yml`), so runs are repeatable and close to a small production
  instance. k6 runs in the same Compose network and calls the backend directly.
- **Open model at a fixed rate** (`constant-arrival-rate`): calls arrive at the target rate however
  slowly the server answers, as independent agents do. A warm-up at half the rate comes first and
  is not measured. The run fails above the target (p95 >= 300 ms, or more than 1% failed calls).
- **Seeded data and keys straight in PostgreSQL** (`seed.sh`): 20 suppliers, 40,000 messy products
  and 100 random agent keys stored as SHA-256 hashes. Re-running replaces only its own suppliers.
- **The rate limiter stays on:** 100 keys used round robin make 30 calls a minute each at 50 calls
  per second. Runs above 100 calls per second raise the limits through the existing settings.
- **Not in CI.** A load test on shared runners is slow and noisy; it runs by hand when something
  on the agent path changes, and against staging before launch.

## Consequences
- The target is met with a wide margin (p95 8.8 ms at 50 calls per second, 6 ms at 2,000); the
  numbers and findings are in `docs/load-test.md`. No backend change was needed.
- Laptop numbers flatter production: the database is next to the backend. The same scripts run
  against staging with its own keys.
- k6 is pinned like the other images, and Dependabot updates it with them (it now also watches
  `infra/loadtest/`).
