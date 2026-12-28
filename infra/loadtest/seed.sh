#!/usr/bin/env bash
# Loads the load test data into the local Docker PostgreSQL and writes the agent keys to keys.txt
# and the buyers' access tokens to buyers.txt (both ignored by git). Run from anywhere; the database must be up and migrated (start the backend once).
# Replaces the data of an earlier run and touches nothing else. Local use only.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
compose=(docker compose -f "$here/../docker-compose.yml")

# run <sql file> <output file> <what a line looks like>
run() {
  "${compose[@]}" exec -T postgres sh -c 'psql -q -X -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"' \
    < "$here/$1" > "$here/$2.tmp"
  local count
  count="$(grep -cE "$3" "$here/$2.tmp" || true)"
  if [ "$count" -ne 100 ]; then
    echo "$1: expected 100 lines, got $count. Output:" >&2
    cat "$here/$2.tmp" >&2
    rm -f "$here/$2.tmp"
    exit 1
  fi
  mv "$here/$2.tmp" "$here/$2"
}

run seed.sql keys.txt '^ash_'
run seed-marketplace.sql buyers.txt '^[A-Za-z0-9_-]{43}$'
echo "Seeded 20 listed suppliers, 100000 products with custom fields, 100 agent keys and 100 buyers (infra/loadtest)."
