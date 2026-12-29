# 0010: Agent rate limits in PostgreSQL

- Status: Accepted
- Date: 2026-12-05

## Context
Every buyer agent key must have a limit on calls, so one key (or a bug in an agent) can't use up the
service. The limit must hold when several backend instances run behind a load balancer, so no state
may live in memory (CLAUDE.md). ARCHITECTURE.md planned Bucket4j with PostgreSQL for this. The same
mechanism is wanted later for login throttling (issue #8).

## Decision
- Our own counter in PostgreSQL, no new library. Table `agentgateway.agent_rate_window` has one row
  per agent, kind of window (`MINUTE`, `DAY`) and window start. A call runs one atomic
  `INSERT ... ON CONFLICT DO UPDATE ... RETURNING call_count` per window, in the same transaction
  that notes "last used". Two instances can't miscount, because the database serialises the row.
- Fixed windows: a minute and a UTC day. Defaults 60 a minute and 5,000 a day per key, from
  `AGENTSHELF_MCP_LIMIT_PER_MINUTE` and `AGENTSHELF_MCP_LIMIT_PER_DAY`. The application refuses to
  start with a limit below 1 or a day limit below the minute limit.
- Checked in the key filter, right after the key is accepted and before any MCP work. Over a limit:
  HTTP 429, `Retry-After` (seconds until the exhausted window ends) and a `ProblemDetail` body. The
  body never contains the key. A revoked or unknown key is still 401 and is not counted.
- A refused call counts too, so an agent that keeps hammering stays refused.
- A recurring db-scheduler task deletes windows older than two days, once an hour.
- `buyer_agent.last_used_at` is set by a bulk update, at most once a minute per key. It does not
  change `version`, so a supplier revoking a key never gets a false conflict.
- Rows carry `supplier_id`, so usage can be read per supplier later (M6 insights).

## Options considered
- **Bucket4j with its PostgreSQL backend:** a smooth token bucket, but a new dependency with its own
  tables and locking, to solve a problem one SQL statement solves here.
- **In-memory limits:** break as soon as two instances run, and reset on every deploy.
- **Redis:** a new piece of infrastructure to run, only for counters.
- **Sliding window log:** exact, but one row per call.

## Consequences
- At a window boundary a key can make up to twice its limit in a short time. That is fine for
  protecting the service, which is the goal. It is not a billing meter.
- Two to three small writes per call (two counters and, once a minute, "last used"). The M6 load
  test will measure it. If it matters, count in batches or move the counters out of PostgreSQL.
- Calls with an unknown key are not limited per IP. Guessing a 256-bit key isn't feasible, and each
  attempt costs one indexed read. Revisit with the M6 security review.
- Login throttling (issue #8) can reuse the same table shape with another kind of key.
- Marketplace (M9 slice 9f, ADR 0027): the calls of all assistants of one buyer are counted together, with the
  same limits, so connecting again doesn't raise them.
