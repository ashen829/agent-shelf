#!/usr/bin/env bash
# Loads the load test data into the local Docker PostgreSQL and writes the agent keys to keys.txt
# (ignored by git). Run from anywhere; the database must be up and migrated (start the backend once).
# Replaces the data of an earlier run and touches nothing else. Local use only.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
compose=(docker compose -f "$here/../docker-compose.yml")

"${compose[@]}" exec -T postgres sh -c 'psql -q -X -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"' \
  < "$here/seed.sql" > "$here/keys.txt.tmp"

count="$(grep -c '^ash_' "$here/keys.txt.tmp" || true)"
if [ "$count" -ne 100 ]; then
  echo "Expected 100 keys, got $count. Output:" >&2
  cat "$here/keys.txt.tmp" >&2
  rm -f "$here/keys.txt.tmp"
  exit 1
fi
mv "$here/keys.txt.tmp" "$here/keys.txt"
echo "Seeded 20 suppliers, 100000 products with custom fields and 100 agent keys (infra/loadtest/keys.txt)."
