#!/usr/bin/env bash
# Asks the chat the 40 questions of questions.mjs and writes the answers to results/ (ignored by git).
# See docs/chat-evaluation.md. With the real Claude this costs money, so it asks first. Local use only.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
sql() {
  docker compose -f "$here/../docker-compose.yml" exec -T postgres \
    sh -c 'psql -q -X -At -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
}

others="$(echo "SELECT count(*) FROM marketplace.listing l JOIN identity.supplier s ON s.id = l.supplier_id
  WHERE l.status = 'LISTED' AND s.name NOT LIKE '% (demo)';" | sql)"
if [ "$others" -ne 0 ]; then
  echo "This database lists $others other suppliers, so the answers can't be checked. Use an empty one:" >&2
  echo "see docs/chat-evaluation.md." >&2
  exit 1
fi

if [ "${1:-}" != "--yes" ]; then
  read -r -p "This asks the chat 41 questions, about \$0.10 to \$1 with the real Claude. Go on? [y/N] " answer
  [ "$answer" = "y" ] || exit 1
fi

sql < "$here/list.sql"
since="$(echo 'SELECT now();' | sql)"
status=0
node "$here/run.mjs" || status=$?
echo "Tokens and cost:"
sql <<SQL
SELECT model || ': ' || count(*) || ' questions, \$' || round(sum(cost_usd), 4) || ' in all, \$'
       || round(avg(cost_usd), 5) || ' each, \$' || max(cost_usd) || ' the highest; '
       || sum(input_tokens + cache_read_tokens + cache_write_tokens) || ' tokens read ('
       || sum(cache_read_tokens) || ' from the cache), ' || sum(output_tokens) || ' written; '
       || round(avg(extract(epoch FROM finished_at - asked_at))::numeric, 1) || ' s each'
FROM chat.question WHERE asked_at >= '$since' GROUP BY model;
SQL
exit "$status"
