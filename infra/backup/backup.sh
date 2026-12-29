#!/bin/sh
# Database backups (ADR 0025).
#
#   backup loop               one backup now, then one every BACKUP_INTERVAL_HOURS (the service)
#   backup now                one backup
#   backup list               the stored backups, oldest first
#   backup restore NAME DB    restore one (or "latest") into the new database DB; reads the age
#                             private key from standard input
#   backup check              is the last backup recent? (container health)
#
# A backup is a pg_dump, encrypted with age for BACKUP_AGE_RECIPIENT before it leaves the server.
# The server only knows the public key, so neither it nor the storage provider can read old backups.
set -eu

: "${PGHOST:?}" "${PGUSER:?}" "${PGPASSWORD:?}" "${PGDATABASE:?}"
: "${BACKUP_S3_ENDPOINT:?}" "${BACKUP_S3_BUCKET:?}"
: "${BACKUP_S3_ACCESS_KEY:?}" "${BACKUP_S3_SECRET_KEY:?}"
INTERVAL_HOURS=${BACKUP_INTERVAL_HOURS:-6}
KEEP_DAYS=${BACKUP_KEEP_DAYS:-30}
DONE=/tmp/last-backup

# rclone reads its "s3" remote from these; nothing is written to disk or shown in process lists.
export RCLONE_CONFIG_S3_TYPE=s3 RCLONE_CONFIG_S3_PROVIDER=Other
export RCLONE_CONFIG_S3_ENDPOINT="$BACKUP_S3_ENDPOINT"
export RCLONE_CONFIG_S3_REGION="${BACKUP_S3_REGION:-us-east-1}"
export RCLONE_CONFIG_S3_ACCESS_KEY_ID="$BACKUP_S3_ACCESS_KEY"
export RCLONE_CONFIG_S3_SECRET_ACCESS_KEY="$BACKUP_S3_SECRET_KEY"
export RCLONE_S3_NO_CHECK_BUCKET=true RCLONE_CONFIG=/dev/null RCLONE_LOG_LEVEL=ERROR
STORE="s3:$BACKUP_S3_BUCKET/${BACKUP_PREFIX:-database}"

log() { echo "$(date -u +%Y-%m-%dT%H:%M:%SZ) $*"; }

backup() {
  : "${BACKUP_AGE_RECIPIENT:?}"
  work=$(mktemp -d)
  trap 'rm -rf "$work"' EXIT
  name="agentshelf-$(date -u +%Y%m%dT%H%M%SZ).dump.age"
  # To a file first, so a dump that breaks half way is never stored as if it were complete.
  pg_dump --format=custom --no-owner --file="$work/dump"
  pg_restore --list "$work/dump" > /dev/null
  age --recipient "$BACKUP_AGE_RECIPIENT" --output "$work/$name" "$work/dump"
  rclone copyto "$work/$name" "$STORE/$name"
  size=$(wc -c < "$work/$name")
  rm -rf "$work"
  trap - EXIT
  touch "$DONE"
  log "Stored $name ($size bytes)"
  if [ -n "${BACKUP_HEARTBEAT_URL:-}" ]; then
    wget -q -T 10 -O /dev/null "$BACKUP_HEARTBEAT_URL" || log "The heartbeat address did not answer"
  fi
  rclone delete --min-age "${KEEP_DAYS}d" "$STORE"
}

list() { rclone lsf "$STORE" | sort; }

restore() {
  name=$1
  target=$2
  [ "$name" != latest ] || name=$(list | tail -n 1)
  [ -n "$name" ] || { log "There are no backups."; exit 1; }
  work=$(mktemp -d)
  trap 'rm -rf "$work"' EXIT
  umask 077
  cat > "$work/key"
  rclone copyto "$STORE/$name" "$work/file"
  age --decrypt --identity "$work/key" --output "$work/dump" "$work/file"
  # A new database only: this fails if it exists, so a restore never overwrites live data.
  createdb --template=template0 "$target"
  pg_restore --no-owner --exit-on-error --dbname="$target" "$work/dump"
  log "Restored $name into the database $target"
}

check() { [ -n "$(find "$DONE" -mmin "-$((INTERVAL_HOURS * 120))" 2> /dev/null)" ]; }

case "${1:-loop}" in
  loop)
    while true; do
      # A new process, so a failed backup is logged and the next one still runs.
      "$0" now || log "BACKUP FAILED: trying again at the next interval"
      sleep "$((INTERVAL_HOURS * 3600))"
    done
    ;;
  now) backup ;;
  list) list ;;
  restore) restore "${2:?which backup (a name or latest)}" "${3:?which new database}" ;;
  check) check ;;
  *) echo "Unknown command: $1" >&2; exit 2 ;;
esac
