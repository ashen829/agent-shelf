# 0011: Logging every agent tool call

- Status: Accepted
- Date: 2026-12-05

## Context
M4 requires "logging of every tool call". The M6 insights dashboard will show top searches,
searches with no results, and calls per agent, so the data must be stored now, per supplier. A tool
call must never get slower or fail because logging did. The query text comes from an AI agent: it is
untrusted.

## Decision
- The gateway publishes an `AgentToolCalled` event after every call (OK, REFUSED, or NOT_FOUND),
  with the supplier, agent, tool, the search query and category, the number of results and the time
  taken. The event is in the public package of `agentgateway`; the new `insights` module listens.
- `insights` stores one row in `insights.agent_event` per event, on its own two-thread pool with a
  queue of 1,000, off the call's thread. A full queue or a database error drops the event and logs a
  warning. These rows are analytics, not records of money, so losing a few in a crash is accepted.
  No outbox or event table is used.
- The agent's text is cleaned in the event itself: control characters become spaces (PostgreSQL
  rejects NUL), blank becomes empty, and at most 200 characters are kept. It is stored and shown as
  data only.
- Events are deleted after 90 days by a daily db-scheduler task. The number of days is the property
  `agentshelf.insights.event-retention-days` (default 90).
- Every call also writes one log line: agent ID, tool, outcome and time. Never the key or the query.
- Calls turned away before a tool runs (401 or 429) are not events: there is no agent call to
  learn from, and the rate limit already counts them.
- `InsightsApi.recentAgentEvents(supplierId, limit)` is the only read for now. It is scoped by
  supplier and has a tenant isolation test.

## Options considered
- **Spring Modulith's event publication registry (`@ApplicationModuleListener`):** retries lost
  events, but needs its own table and writes a row before the real row. Too heavy for analytics.
- **Insert inside the tool call:** simplest, but a database slowdown would slow every agent call.
- **Log lines only:** nothing for the dashboard to query, and per-supplier reads need a database.

## Consequences
- Easier: the dashboard (M6) only reads a table; quotes can publish their own events the same way.
- Harder: events can be lost in a crash or under heavy load, and arrive a moment after the call.
  Do not use them for billing or limits (the rate limit has its own counters).
- Watch: row growth at about 90 days of calls. The M6 load test should check the table size and the
  purge, and the queue size if calls come in bursts.
