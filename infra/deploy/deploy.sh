#!/bin/bash
# Runs on the server: ./deploy.sh IMAGE_TAG
# Backs up the database, starts the new version, and goes back to the last one if it isn't healthy.
set -euo pipefail
cd "$(dirname "$0")"

tag=${1:?which image tag}
[[ $tag =~ ^[A-Za-z0-9_.-]+$ ]] || { echo "Not an image tag: $tag" >&2; exit 2; }
previous=$(cat .deployed 2> /dev/null || true)
wait=${DEPLOY_WAIT_SECONDS:-240}

compose() { IMAGE_TAG=$1 docker compose "${@:2}"; }

compose "$tag" pull --quiet
if [[ -n $previous ]]; then
  compose "$previous" run --rm --no-deps backup now
fi

if compose "$tag" up --detach --remove-orphans --wait --wait-timeout "$wait" caddy; then
  compose "$tag" exec -T caddy caddy reload --config /etc/caddy/Caddyfile
  # Everything else: the backups, and the collector where it is switched on.
  compose "$tag" up --detach --remove-orphans
  echo "$tag" > .deployed
  echo "Deployed $tag"
  exit 0
fi

echo "$tag did not become healthy. Its last log lines:" >&2
compose "$tag" logs --tail 50 backend >&2
if [[ -n $previous ]]; then
  echo "Going back to $previous" >&2
  compose "$previous" up --detach --wait --wait-timeout "$wait" caddy
fi
exit 1
