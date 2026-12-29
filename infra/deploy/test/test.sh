#!/bin/bash
# Tests the deployment on this computer: the real compose.yml and deploy.sh over HTTPS, a backup,
# and a restore compared table by table. Uses its own Docker project, ports and throwaway secrets,
# and removes them at the end. Needs Docker, Node, and the three images built with the tag "test"
# (IMAGE_PREFIX=local): see "Test the deployment" in CLAUDE.md.
set -euo pipefail

# The cleanup at the end removes this Docker project with its volumes, so it must be this run's own.
if [ -n "$(docker ps --all --quiet --filter label=com.docker.compose.project=agentshelf-deploytest)" ] ||
  [ -n "$(docker volume ls --quiet --filter label=com.docker.compose.project=agentshelf-deploytest)" ]; then
  echo "The Docker project agentshelf-deploytest already exists. Look at it and remove it first." >&2
  exit 1
fi

here=$(cd "$(dirname "$0")" && pwd)
work=$(mktemp -d)
cp -R "$here/.." "$work/deploy"
mkdir "$work/seaweedfs" && cp "$here/../../seaweedfs/s3.json" "$work/seaweedfs/"
cd "$work/deploy"
# The outside services' file sits one folder deeper; keep its relative path valid.
sed 's#\.\./\.\./seaweedfs#../seaweedfs#' "$here/compose.yml" > test.yml

export COMPOSE_PROJECT_NAME=agentshelf-deploytest COMPOSE_FILE=compose.yml:test.yml
export IMAGE_TAG=test IMAGE_PREFIX=local
site=https://localhost:28543

finish() {
  code=$?
  if [ $code -ne 0 ]; then docker compose logs --tail 40 backend caddy backup || true; fi
  docker compose down --volumes --timeout 5 > /dev/null 2>&1 || true
  rm -rf "$work"
  [ $code -eq 0 ] && echo "All deployment checks passed." || echo "FAILED" >&2
}
trap finish EXIT
ok() { echo "ok: $*"; }
fail() { echo "FAILED: $*" >&2; exit 1; }

docker run --rm --entrypoint age-keygen local/agentshelf-backup:test > key.txt 2> /dev/null
cat > .env <<EOF
ENVIRONMENT=test
APP_DOMAIN=localhost
ACME_EMAIL=nobody@example.com
HTTP_PORT=28580
HTTPS_PORT=28543
POSTGRES_PASSWORD=$(openssl rand -hex 16)
EMAIL_FROM=AgentShelf <no-reply@localhost>
SMTP_HOST=mailpit
SMTP_PORT=1025
SMTP_AUTH=false
SMTP_STARTTLS=false
SITE_ROBOTS=all
MARKETPLACE_ENABLED=true
STOREFRONT_ENABLED=true
SITE_CONTACT_EMAIL=help@example.com
SITE_OPENAI_CHALLENGE=test-token
BACKUP_AGE_RECIPIENT=$(sed -n 's/^# public key: //p' key.txt)
BACKUP_S3_ENDPOINT=http://seaweedfs:8333
BACKUP_S3_BUCKET=agentshelf-backups
BACKUP_S3_ACCESS_KEY=local-access-key
BACKUP_S3_SECRET_KEY=local-secret-key
MEDIA_ENABLED=true
MEDIA_ORIGIN=http://localhost:28533/agentshelf-public
MEDIA_S3_ENDPOINT=http://seaweedfs:8333
MEDIA_S3_ACCESS_KEY=local-access-key
MEDIA_S3_SECRET_KEY=local-secret-key
COMPOSE_PROFILES=telemetry
TELEMETRY_ENABLED=true
TELEMETRY_ENDPOINT=http://telemetry:4318
TELEMETRY_AUTHORIZATION=Basic $(printf 'test:test' | base64)
EOF

docker compose up --detach --wait seaweedfs mailpit telemetry
for bucket in agentshelf-backups agentshelf-private agentshelf-public; do
  echo "s3.bucket.create -name $bucket"
done | docker compose exec -T seaweedfs weed shell > /dev/null

# The images are only on this computer, so there is nothing to pull.
sed -i.bak '/ pull --quiet$/d' deploy.sh
./deploy.sh test
ok "deploy.sh starts a new server"

# The whole answer first, then its text: "get ... | grep -q" stops reading at the first match, and with
# pipefail a download that is cut off that way counts as failed.
get() {
  local answer
  answer=$(curl --silent --insecure "$@") || return
  printf '%s\n' "$answer"
}
has() { grep "$@" > /dev/null; }
headers=$(get --head "$site/")
grep -qi '^strict-transport-security: max-age=31536000' <<< "$headers" || fail "no HSTS header"
grep -qi '^content-security-policy: ' <<< "$headers" || fail "no Content-Security-Policy"
[ "$(curl --silent --output /dev/null --write-out '%{http_code}' http://localhost:28580/)" = 308 ] ||
  fail "http is not sent to https"
ok "https with security headers, http redirects"

grep -qi '^x-robots-tag: all' <<< "$headers" || fail "search engines may not list the website"
get --head "$site/login" | has -i '^x-robots-tag: noindex' || fail "search engines may list the app"
get "$site/for-buyers" | has '<h1[^>]*>Ask your assistant' || fail "the website is not finished HTML"
for page in / /for-buyers /login; do
  get "$site$page" | grep -oE '<script[^>]*>' | grep -vE ' src=|application/json' && fail "$page has an inline script"
done
get "$site/robots.txt" | has -x "Sitemap: $site/sitemap.xml" || fail "robots.txt has a wrong address"
get "$site/sitemap.xml" | has "<loc>$site/for-buyers</loc>" || fail "the sitemap has a wrong address"
for page in /shop '/shop?q=pipe' /shop/suppliers; do
  get --head "$site$page" | has -i '^x-robots-tag: all' || fail "search engines may not list $page"
done
get --head "$site/shopping" | has -i '^x-robots-tag: noindex' || fail "search engines may list any address"
get "$site/shop/sitemap.xml" | has "<loc>https://localhost[:0-9]*/shop/suppliers</loc>" || fail "no sitemap of the shop"
get --head "$site/shop/sitemap.xml" | has '^HTTP.* 200' || fail "the sitemap of the shop refuses HEAD"
ok "the website is finished HTML that search engines may list"

get "$site/.well-known/security.txt" | has -x "Contact: mailto:help@example.com" || fail "no security.txt"
[ "$(get "$site/.well-known/openai-apps-challenge")" = test-token ] || fail "OpenAI can not check the domain"
ok "security contact and domain check are public"

get --head "$site/api/v1/auth/me" | grep -i '^set-cookie: XSRF-TOKEN' | has -i '; secure' ||
  fail "the app does not know that the browser uses https"
ok "cookies are marked Secure"

get "$site/actuator/health" | has '"status"' && fail "health details are public"
ok "the health endpoint is not public"

# 21 failed logins, each claiming another address: the per-address limit (20) must still count them.
get --cookie-jar jar --output /dev/null "$site/api/v1/auth/me"
csrf=$(awk '$6 == "XSRF-TOKEN" { print $7 }' jar)
for i in $(seq 21); do
  status=$(get --cookie jar --header "X-XSRF-TOKEN: $csrf" --header "X-Forwarded-For: 203.0.113.$i" \
    --json "{\"email\":\"nobody$i@example.com\",\"password\":\"wrong password $i\"}" \
    --output /dev/null --write-out '%{http_code}' "$site/api/v1/auth/login")
done
[ "$status" = 429 ] || fail "a client can fake its address to get around the login limit ($status)"
ok "a faked X-Forwarded-For does not get around the login limit"

head -c 9000000 /dev/zero > big.csv
status=$(get --cookie jar --header "X-XSRF-TOKEN: $csrf" --form file=@big.csv \
  --output /dev/null --write-out '%{http_code}' "$site/api/v1/imports")
[ "$status" = 401 ] || fail "a 9 MB upload does not reach the app ($status)"
ok "a 9 MB upload reaches the app"

# The demo suppliers sign up, import, add photos and are searched by an agent, all over https. The
# certificate comes from Caddy's own test authority here, so Node is told not to check it.
NODE_TLS_REJECT_UNAUTHORIZED=0 NODE_NO_WARNINGS=1 DEMO_BASE_URL=$site \
  DEMO_MAILPIT_URL=http://localhost:28525 DEMO_PHOTOS=1 node "$here/../../demo/load.mjs" > demo.log 2>&1 ||
  { cat demo.log; fail "the demo data did not load"; }
ok "sign-up, import, photos and agent search work"

# Every metric an alert uses must arrive under exactly that name, or the alert can never fire.
needed=$(sed 's/#.*//' "$here/../../observability/alerts.yml" |
  grep -oE '\b(jvm|http|agentshelf|system)_[a-z_]+' | sort -u)
for _ in $(seq 40); do
  curl --silent http://localhost:28464/metrics > metrics.txt || true
  missing=$(for name in $needed; do grep -q "^${name}[{ ]" metrics.txt || echo "$name"; done)
  [ -z "$missing" ] && break
  sleep 1
done
[ -z "$missing" ] || { grep -oE '^[a-z_]+' metrics.txt | sort -u; fail "metrics missing: $missing"; }
grep -q 'job="test/agentshelf"' metrics.txt || fail "metrics do not name the environment"
grep '^agentshelf_job_milliseconds_count{' metrics.txt | has 'error="none"' || fail "job results changed their name"
ok "every metric that an alert uses arrives ($(wc -w <<< "$needed" | tr -d ' '))"

# Give the quiet services something to log.
docker compose exec -T postgres psql -U agentshelf -qc 'SELECT pg_reload_conf()' > /dev/null
docker compose exec -T caddy caddy reload --force --config /etc/caddy/Caddyfile > /dev/null 2>&1
sleep 6 # the trace and log batches of the last calls
docker compose cp telemetry:/data/received.json received.json > /dev/null 2>&1
node "$here/telemetry.mjs" received.json || fail "traces or logs are wrong"
ok "traces and logs arrive, belong together and hold no personal data or keys"

# Nothing may write between the backup and the comparison.
docker compose stop backend > /dev/null 2>&1
docker compose run --rm --no-deps backup now
docker compose run --rm --no-deps -T backup restore latest agentshelf_restored < key.txt
rows() {
  docker compose exec -T postgres psql -U agentshelf -d "$1" -qAt <<'SQL'
SELECT format('SELECT %L, count(*), coalesce(md5(string_agg(t::text, E''\n'' ORDER BY t::text)), '''') FROM %I.%I t',
              schemaname || '.' || tablename, schemaname, tablename)
FROM pg_tables
WHERE schemaname NOT IN ('pg_catalog', 'information_schema', 'tiger', 'tiger_data', 'topology')
ORDER BY 1 \gexec
SQL
}
rows agentshelf > live.txt
rows agentshelf_restored > restored.txt
grep -q '^catalog.product|750|' live.txt || fail "the live database does not have the demo products"
diff live.txt restored.txt || fail "the restored database differs"
ok "a restored backup has the same rows in all $(wc -l < live.txt | tr -d ' ') tables"

docker compose run --rm --no-deps -T backup restore latest agentshelf < key.txt > /dev/null 2>&1 &&
  fail "a restore overwrote the live database"
ok "a restore refuses to overwrite a database"

# The app runs on the restored database, as after a real restore.
echo 'POSTGRES_DB=agentshelf_restored' >> .env
./deploy.sh test
get "$site/api/v1/auth/me" | has '"status":401' || fail "the app does not answer after the restore"
ok "the app runs on the restored database"

# A version that can't start: deploy.sh must fail and leave the old one running.
printf 'FROM local/agentshelf-backend:test\nENTRYPOINT ["false"]\n' |
  docker build --quiet --tag local/agentshelf-backend:broken - > /dev/null
for image in frontend backup; do docker tag "local/agentshelf-$image:test" "local/agentshelf-$image:broken"; done
if DEPLOY_WAIT_SECONDS=60 ./deploy.sh broken > broken.log 2>&1; then fail "a broken version was deployed"; fi
get "$site/api/v1/auth/me" | has '"status":401' || { cat broken.log; fail "no way back"; }
[ "$(cat .deployed)" = test ] || fail "the wrong version is recorded"
docker rmi local/agentshelf-{backend,frontend,backup}:broken > /dev/null
ok "a broken version is rolled back"
