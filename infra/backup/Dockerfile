# syntax=docker/dockerfile:1
# Encrypted database backups to S3-compatible storage, and restores (ADR 0025).
# The PostgreSQL client must be the server's major version (infra/deploy/compose.yml).
FROM alpine:3.25
RUN apk add --no-cache age postgresql18-client rclone \
 && adduser -S -D -H backup
COPY backup.sh /usr/local/bin/backup
USER backup
WORKDIR /tmp
# Healthy while the last backup is newer than two intervals.
HEALTHCHECK --interval=60s --timeout=5s --start-period=10m --retries=3 CMD ["backup", "check"]
ENTRYPOINT ["backup"]
CMD ["loop"]
