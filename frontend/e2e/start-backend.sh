#!/usr/bin/env sh
# Starts the built backend for the end-to-end tests (Playwright runs this; see playwright.config.ts).
# Build the jar first:  cd backend && ./mvnw -DskipTests package
# The `local` profile reads the database settings from infra/.env, or from POSTGRES_* variables.
set -eu
cd "$(dirname "$0")/../../backend"

JAR=$(ls target/agentshelf-backend-*.jar 2>/dev/null | grep -v '\.original$' | head -n 1 || true)
if [ -z "$JAR" ]; then
  echo "Backend jar not found. Build it first: cd backend && ./mvnw -DskipTests package" >&2
  exit 1
fi

# Prefer a Java 25 found by macOS, even if JAVA_HOME points to an older JDK. CI sets JAVA_HOME.
if [ -x /usr/libexec/java_home ] && JDK25=$(/usr/libexec/java_home -v 25 2>/dev/null); then
  JAVA="$JDK25/bin/java"
else
  JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
fi

VERSION=$("$JAVA" -XshowSettings:properties -version 2>&1 | sed -n 's/^ *java.specification.version = //p')
if [ "${VERSION%%.*}" -lt 25 ] 2>/dev/null; then
  echo "The backend needs Java 25 or newer, found $VERSION at $JAVA." >&2
  exit 1
fi

# The `e2e` profile swaps Claude for a fake AI model that answers at once (no key, no network),
# and AI suggestions are switched on so the review flow can be tested in the browser.
export AGENTSHELF_ENRICHMENT_ENABLED=true
export AGENTSHELF_MCP_ENABLED=true
export AGENTSHELF_MARKETPLACE_ENABLED=true
# The public shop. All tests come from one address.
export AGENTSHELF_STOREFRONT_ENABLED=true
export AGENTSHELF_STOREFRONT_LIMIT_PER_MINUTE=2000
export AGENTSHELF_STOREFRONT_LIMIT_PER_DAY=1000000
# The chat answers with a built-in fake model (E2eChatModel).
export AGENTSHELF_CHAT_ENABLED=true
export AGENTSHELF_CHAT_VISITORS_ENABLED=true
# All tests come from one address, and may be repeated all day.
export AGENTSHELF_CHAT_NETWORK_QUESTIONS_PER_DAY=1000
export AGENTSHELF_SITE_COMPANY='Example Company'
export AGENTSHELF_SITE_CONTACT_EMAIL=help@agentshelf.test
export AGENTSHELF_SITE_PRIVACY_URL=https://legal.example/privacy
export AGENTSHELF_SITE_BUYER_TERMS_URL=https://legal.example/buyers
export AGENTSHELF_SITE_BUYER_TERMS_VERSION=2027-01-01
export AGENTSHELF_SITE_SUPPLIER_AGREEMENT_URL=https://legal.example/suppliers
export AGENTSHELF_SITE_SUPPLIER_AGREEMENT_VERSION=2027-01-01
export AGENTSHELF_OAUTH_CLIENT_HOSTS=assistant.test
# The first platform admin gets an invitation when the backend starts (ADR 0029).
export AGENTSHELF_ADMIN_EMAIL="${E2E_ADMIN_EMAIL:-root@agentshelf.test}"
# Sign-up links are emailed (ADR 0017): send through Mailpit, where the tests read them.
export AGENTSHELF_EMAIL=smtp
export SPRING_MAIL_HOST="${E2E_MAIL_HOST:-localhost}"
export SPRING_MAIL_PORT="${E2E_MAIL_PORT:-1025}"
export AGENTSHELF_APP_URL="${AGENTSHELF_APP_URL:-http://localhost:4200}"
# Product photos in the local SeaweedFS (`docker compose -f infra/docker-compose.yml --profile media
# up -d --wait`). These keys only work with that local service.
export AGENTSHELF_MEDIA_ENABLED="${AGENTSHELF_MEDIA_ENABLED:-true}"
export AGENTSHELF_MEDIA_S3_ENDPOINT="${AGENTSHELF_MEDIA_S3_ENDPOINT:-http://localhost:8333}"
export AGENTSHELF_MEDIA_S3_ACCESS_KEY="${AGENTSHELF_MEDIA_S3_ACCESS_KEY:-local-access-key}"
export AGENTSHELF_MEDIA_S3_SECRET_KEY="${AGENTSHELF_MEDIA_S3_SECRET_KEY:-local-secret-key}"
export AGENTSHELF_MEDIA_S3_CREATE_BUCKETS="${AGENTSHELF_MEDIA_S3_CREATE_BUCKETS:-true}"
export AGENTSHELF_MEDIA_PUBLIC_URL="${AGENTSHELF_MEDIA_PUBLIC_URL:-http://localhost:8333/agentshelf-public}"
exec "$JAVA" -jar "$JAR" --spring.profiles.active=local,e2e
