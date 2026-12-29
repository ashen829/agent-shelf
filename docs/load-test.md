# Load test of the MCP tools

The target (M6, M7): `search_products` handles **50 calls per second with p95 latency under 300 ms**,
over 100,000 products with custom fields.
The test uses [k6](https://grafana.com/docs/k6/), run from its Docker image, against the
one-command Docker stack (ADR 0018). The files are in `infra/loadtest/`.

## Run it

Only Docker is needed. From the repository root:

1. Start the stack with the backend capped at 2 CPUs and 1 GB (a small production instance):
   `docker compose -f infra/docker-compose.yml -f infra/loadtest/compose.yml --profile app up --build -d --wait`
2. Load the test data and write the agent keys to `infra/loadtest/keys.txt` (ignored by git):
   `infra/loadtest/seed.sh`
3. Run the target scenario (1 minute warm-up at 25 calls per second, then 5 minutes at 50):
   `docker compose -f infra/docker-compose.yml -f infra/loadtest/compose.yml run --rm k6 run search.js`
   The run fails if p95 is 300 ms or more, or if more than 1% of calls fail.
4. Optional, for information: the read tools in a mix (60% search, 20% `get_product`, 10%
   `get_price`, 10% `check_stock`): `... run --rm k6 run mixed.js`

5. The marketplace (M9): start the stack in step 1 with `AGENTSHELF_MARKETPLACE_ENABLED=true` in front, then
   `... run --rm k6 run marketplace.js`. 100 buyers' assistants search all 20 suppliers at once: 85%
   `search_products`, 10% `get_product`, 5% `list_categories`. The tokens in `buyers.txt` last a day.

6. The chat (M11): start the stack with a made-up AI that takes 2 seconds per call and costs nothing, by adding
   `-f infra/loadtest/chat.yml` to the command of step 1. Then `... run --rm k6 run chat.js` (1.5 minutes).

7. The public shop (M12): start the stack with `AGENTSHELF_MARKETPLACE_ENABLED=true AGENTSHELF_STOREFRONT_ENABLED=true` in
   front, then `... run --rm k6 run shop.js`.

Settings: `RATE` (calls per second), `DURATION`, `WARMUP`, and `LOADTEST_BACKEND_CPUS` /
`LOADTEST_BACKEND_MEMORY` for the backend's size. Add `--summary-export /results/<name>.json` to
keep the numbers in `infra/loadtest/results/` (ignored by git).

**Above 100 calls per second**, raise the per-key limits first, or most calls get `429` (100 keys
at 60 calls a minute each make at most 100 a second). Recreate the backend with
`AGENTSHELF_MCP_LIMIT_PER_MINUTE=100000 AGENTSHELF_MCP_LIMIT_PER_DAY=10000000` set, and run the
same `up` command without them afterwards to go back to the defaults.

### The test data

`seed.sh` loads 20 suppliers (`loadtest-01` to `loadtest-20`) with **100,000 products** in all: two
with 23,000, the others with 3,000. Hardware names are written the messy way price lists are, about
2% are archived and 4% have no category. The others have six custom fields (a choice, a text, two
numbers, a yes/no and a date), and four in ten have a location around one of four cities. There are
quantity prices on about a third, and order rules with an 8% maximum discount that caps some of
them. Each supplier gets 5 agent keys (100 keys). The keys are random; only their SHA-256 hash is
stored, as the app does.

Running it again first removes the earlier run's suppliers and everything that belongs to them
(products, rules, keys, rate counters, Insights events) and touches nothing else. It is for local
databases only: never point it at staging or production.

### What a call does

k6 calls `POST /mcp` directly on the backend inside the Compose network, one JSON-RPC
`tools/call` per request (the MCP transport is stateless, so there is no session to open). Keys
are used round robin, so at 50 calls per second each key makes 30 a minute: the rate limiter is
on the path, as it is for real agents. The searches are a mix:

- 60% words: 1 to 3 words from the product vocabulary, 5% of them words no product has, some with a
  category, a maximum price or page 2.
- 25% custom fields: a category with one or two field filters (choice, number range, yes/no, date).
- 15% near a place, within 10 to 200 km.

Half of the last two kinds have no words, so they match many more products, and "near" then sorts by
distance. The summary shows each kind apart.

## Results

### The public shop over 100,000 products (M12)
2026-12-29, same laptop and backend size as below. 40 seconds after a 15-second warm-up, 2,000 calls at 50 per second,
no errors. All 20 suppliers in the shop.

| `shop.js` | p95 before | p95 after |
|---|---|---|
| All calls (the target: 300 ms) | 479 ms | **109 ms** |
| Browsing everything, without words | **878 ms** | 125 ms |
| Words | 302 ms | 52 ms |
| Words with a price limit, cheapest first | 161 ms | 23 ms |
| Home page / filters' choices | 267 / 287 ms | 42 / 66 ms |
| Product / similar products | 174 / 208 ms | 10 / 31 ms |

**The target is met.** Before, every match got an `md5` for the daily mix and all matches were sorted twice, on disk. Now
it is PostgreSQL's own hash, one sort in memory, and only the page itself is numbered. Assistants' and buyers' searches use
the same query.

**With subcategories, filters and variants** (ADR 0039, 0040; a third of the products in groups of up to 6 variants, 4% of the
calls each for a category and its filters, 3% for chosen filters): two runs of 40 seconds, 2,000 calls each, no errors. All
calls 129 and 127 ms (p95), browsing everything 146 and 139 ms, a category 39 ms, its filters 86 and 84 ms, chosen filters
21 and 19 ms. The filters took 454 ms at first. Now equal values are counted before they are unpacked, and PostgreSQL no
longer compiles these short queries (`jit`).

**With suggestions while typing** (ADR 0037; 15% of the calls are searches with words and 20% suggestions, two letters and
more): two runs of 30 seconds, 1,500 calls each, no errors. Suggestions 50 and 48 ms (p95), all calls 142 and 118 ms. A run
directly after starting the backend and reloading the data missed the target (339 ms, suggestions 253 ms); pages that
hadn't changed were as slow in it. So don't send full traffic to an instance in its first minute.

### The chat next to the marketplace search (M11 slice 11f)
2026-12-29, same laptop and backend size as below (2 CPUs, 1 GB). 18 visitors get answers all the time while
buyers' assistants search at 50 calls per second; then 60 visitors ask at once. 2,230 requests, no errors.

| `chat.js` | p95 | Goal |
|---|---|---|
| Marketplace search meanwhile | 190 ms (median 20 ms) | 300 ms |
| First sign of an answer | 141 ms | 300 ms |
| Whole answer (2 calls of 2 seconds) | 4.7 s | 6 s |
| "Many people are chatting" when all places are taken | 45 ms | 500 ms |

**The goals are met.** The backend had just started, which explains most of the difference to the search alone
(50 ms). Answers wait for the AI on virtual threads and hold no database connection.

### The marketplace: 100 buyers across 20 suppliers (M9 slice 9i)
2026-12-29, same laptop and backend size as below. A short run: 40 seconds measured after a 15-second
warm-up (`WARMUP=15s DURATION=40s`), about 2,000 calls, no errors.

| `marketplace.js` at 50 calls/s | p95 before | p95 after | p99 after |
|---|---|---|---|
| All calls (the target) | 132 ms | **50 ms** | 67 ms |
| Words | 125 ms | 48 ms | 61 ms |
| Custom field filters | 42 ms | 20 ms | 30 ms |
| Near a place | **367 ms** | 68 ms | 77 ms |
| `get_product` | 17 ms | 10 ms | 17 ms |
| `list_categories` | **363 ms** | 42 ms | 57 ms |

**The target is met.** Before, the list of supplier IDs was sent as text and cast to `uuid[]`, and
PostgreSQL read that text again for every product it looked at. Now it is sent as a real array, and
marketplace searches are planned for their own values. A search is also stopped after 2 seconds.
`list_categories` varied between runs before the change (40 to 363 ms).

### 100,000 products with custom fields (M7 slice 7h)
2026-12-29, same laptop and backend size as below. A short run: 35 seconds measured after a
15-second warm-up (`WARMUP=15s DURATION=35s`), 1,751 calls, no errors.

| `search.js` at 50 calls/s | p50 | p95 | p99 |
|---|---|---|---|
| All searches (the target) | 8.5 ms | **28 ms** | 48 ms |
| Words | 8.0 ms | 25 ms | 42 ms |
| Custom field filters | 7.7 ms | 20 ms | 28 ms |
| Near a place | 12.6 ms | 44 ms | 63 ms |

**The target is met about ten times over**, so the JSONB filters (ADR 0020) and sorting by
`ST_Distance` (ADR 0022) stay as they are.

### 40,000 products without custom fields (M6)
2026-12-17, on an Apple M4 laptop (10 cores, 24 GB) with Docker Desktop; backend capped at 2 CPUs
and 1 GB; PostgreSQL 18 in the same Docker. Every result comes from the measured part of a run,
after the warm-up.

| Scenario | Rate (calls/s) | Calls | p50 | p95 | p99 | Errors |
|---|---|---|---|---|---|---|
| `search.js` (the target) | 50 | 15,000 | 4.8 ms | **8.8 ms** | 10.7 ms | 0 |
| `mixed.js`, search | 50 (60% of it) | | | 9.7 ms | | 0 |
| `mixed.js`, `get_product` / `get_price` / `check_stock` | 50 (40% of it) | | | 5.6 / 5.6 / 4.8 ms | | 0 |
| `search.js`, limits raised | 200 | 24,001 | 1.8 ms | 3.8 ms | 4.9 ms | 0 |
| `search.js`, limits raised | 400 | 48,001 | 1.3 ms | 2.7 ms | 3.4 ms | 0 |
| `search.js`, limits raised | 1,000 | 60,002 | 1.4 ms | 3.2 ms | 4.8 ms | 0 |
| `search.js`, limits raised | 2,000 | 119,994 | 2.4 ms | 6.0 ms | 10.1 ms | 0 |

**The target is met with a wide margin:** p95 is 8.8 ms against 300 ms, and one small instance
still answers 40 times the target rate well under it. (Latency is lower at 200 to 1,000 calls per
second than at 50, most likely because the JVM and the connections stay hot when busier.) The search SQL runs
under 1 ms on 2,000 products per supplier, using `product_search_trgm_ix` and the
`(supplier_id, status, …)` indexes; nothing needed to change.

What we learned:

- **The rate limiter holds under load.** With the default limits, a run at 1,000 calls per second
  from 100 keys was refused with `429` and `Retry-After` within about 1 ms per call, and the
  counters in PostgreSQL stayed exact.
- **Insights drops events above about 1,000 calls per second** on this instance: its queue (2
  threads, 1,000 events) fills up, and about 13% of events were dropped at 2,000 calls per second.
  Each drop is logged. At 50 and 400 calls per second every event was stored. This is by design
  (Insights is analytics, ADR 0015); if one instance ever carries that much traffic, batch the
  inserts or make the queue bigger.
- **The database pool (Hikari's default of 10) is enough.** Every call uses about 8 short
  statements, and the pool never became the limit at 2,000 calls per second.

These are laptop numbers with the database next to the backend. Run the same test against staging
once it exists, before calling production fast: put keys of staging test suppliers in `keys.txt`
(never seed staging with `seed.sh`) and add `-e BASE_URL=https://<staging host>` to step 3.
