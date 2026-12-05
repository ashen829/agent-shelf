# 0015: The insights report

- Status: Accepted
- Date: 2026-12-05

## Context
Suppliers want to know what AI buying agents look for, which searches find nothing (products they
could add), what each agent does, and how often they approve quotes. The raw data is the
`agent_event` table (ADR 0011) and the quotes table (ADR 0012).

## Decision
- **One read-only report**, `GET /api/v1/insights?days=N`, scoped to the signed-in supplier. `days`
  is 1 to 90 (events are deleted after 90 days, ADR 0011). The page offers 7, 30 and 90; the API
  accepts any value in range.
- **What counts as a search:** a successful `search_products` call with a query. Top searches need
  at least one result; searches with no results need zero. Refused calls are not searches.
- **Grouping:** queries are grouped ignoring case and repeated spaces; the newest spelling is shown.
  Tables show 20 rows, agents 50.
- **Approval rate** = approved / (approved + rejected + expired), for quotes created in the period.
  Quotes still pending are not counted. With nothing ended the rate is `null`, shown as a dash.
  A pending quote past its expiry date counts as expired, even before the hourly job runs.
- **Agent names are a snapshot.** The event stores `agent_name` when the call happens. Migration
  V19 filled existing rows once from `buyer_agent`. This keeps history stable and avoids a join
  into another module.
- **Module boundary:** `insights` reads per-agent quote counts through `QuotesApi`, not tables.
  Quote counts come from SQL aggregates, so no quote rows are loaded.
- Search text comes from agents, so the dashboard shows it as plain text only.

## Consequences
- The report is computed on request from indexed tables (`agent_event_search_ix`, and the existing
  quote indexes). If it gets slow for very busy suppliers, add a daily summary table later.
- Numbers and tables only for now; charts can follow without an API change.
- `insights` now depends on `quotes`; the dependency is one way and checked by Modulith.
