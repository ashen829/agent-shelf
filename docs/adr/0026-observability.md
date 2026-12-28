# 0026: Metrics, traces, logs and alerts

- Status: Accepted
- Date: 2026-12-29

## Context
On a server nobody is watching, we must learn about errors and slowness before a supplier tells us.
Until now there were only JSON logs with a request ID, on the server itself. The provider that will
store the data is not chosen yet.

## Decision
- **OpenTelemetry** with Spring Boot's own starter. The backend sends metrics and traces with OTLP to
  a **collector** on the same server. The collector also reads the containers' logs and the server's
  CPU, memory and disk, and sends everything to one OTLP address: Grafana Cloud or any other
  provider, chosen with two settings. It is off by default.
- Beyond Spring's defaults, every MCP tool call (`agentshelf.mcp.call`: tool, outcome) and every
  background job (`agentshelf.job`: task) is timed and traced, and AI tokens are counted
  (`agentshelf.ai.tokens`).
- **Alerts** are Prometheus rules in the repository (`infra/observability/alerts.yml`), tested with
  `promtool` in CI. The deployment test also checks that every metric they use really arrives under
  that name.
- **Backups** call a heartbeat address after each success. An outside service warns when the calls
  stop, which also works when the whole server is gone.

## Privacy and security
- Metrics carry no supplier or agent IDs. Traces carry routes and IDs, never request bodies, search
  texts or email addresses. The deployment test looks for emails, agent keys and sign-up links in
  everything that is sent.
- Trace headers from outside are ignored: a caller could otherwise choose trace IDs or switch off
  tracing for its own calls.
- The collector has read access to the server's log files and disk, no extra rights and no open port.

## Options considered
- **Provider's own agent** (Datadog, New Relic): quick, but ties us to one provider and its price.
- **Prometheus, Loki, Tempo and Grafana on the same server**: nothing leaves the server, but four more
  services to run, and they go down together with what they watch.
- **Logs through the app's OTLP exporter**: would miss Caddy, PostgreSQL, the backups and a backend
  that dies while starting.

## Consequences
- All requests are traced (`AGENTSHELF_TRACE_SAMPLING=1.0`). Lower it when the volume costs too much.
- SQL statements are not traced. Add that when a slow request can't be explained without it.
- The first start of the collector skips log lines written before it; later containers are read from
  their first line.
- Alert thresholds are a first guess. Adjust them after some weeks with pilots.
