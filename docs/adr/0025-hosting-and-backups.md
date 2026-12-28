# 0025: Hosting, deployment and backups

- Status: Accepted
- Date: 2026-12-29

## Context
Pilot suppliers need a staging environment (M8), and production should use the same setup (M10).
One person runs it, traffic is small, and the hosting account is not chosen yet. The load test meets
its target with one backend limited to 2 CPUs and 1 GB (`load-test.md`).

## Decision
Each environment is **one Linux server running Docker Compose** (`infra/deploy/`), at any provider.

- **Caddy** terminates HTTPS and gets and renews certificates by itself. It is the only service with
  open ports. PostgreSQL is on an internal network without internet access.
- **Images** of every green commit on `main` go to GitHub's container registry, tagged with the commit
  SHA. CI deploys them to staging over SSH. Production is started by hand with a SHA that ran on staging.
- **`deploy.sh`** backs up the database, starts the new version, waits until it is healthy, and goes
  back to the previous version if it isn't.
- **Backups** are a `pg_dump` every 6 hours and before every deploy, encrypted with `age` before they
  leave the server, in a private S3-compatible bucket, kept 30 days. The server has only the public
  key. A restore always goes into a new database, never over the live one.
- **Photos and backups** use S3-compatible storage outside the server (for example Cloudflare R2).
- **Secrets** are in one file on the server, readable by its owner only.

`infra/deploy/test/test.sh` runs all of this in CI on every pull request, with a restore compared
table by table.

## Options considered
- **One server with Compose (chosen)**: cheap, no lock-in, the same files as local development. The
  server is a single point of failure.
- **Platform services (Fly.io, Render, Railway)**: less to run, but each has its own configuration,
  and PostGIS, backups and network rules differ for each.
- **Kubernetes or a large cloud's container service**: scales further, but far too much to run for
  one person and a few pilots.
- **Managed PostgreSQL**: point-in-time recovery and less work. Costs more. It can replace the
  container later: the app only needs a database address and the PostGIS extension.
- **Continuous archiving (pgBackRest, WAL-G)**: loses minutes instead of hours, but is harder to run
  and to test. Chosen for later, see below.

## Consequences
- Up to **6 hours of data can be lost** if the server's disk is lost. That is acceptable for pilots.
  Before paying customers depend on it, move to managed PostgreSQL or continuous archiving.
- A deploy makes the app unavailable for some seconds while the backend restarts. Two backends behind
  Caddy would remove that; the backend is stateless, so it is possible.
- Migrations must work with the previous version of the code too (add first, remove one release
  later), because a rollback does not undo them.
- The deploy user is in the `docker` group, which is as powerful as root on that server. Its key exists
  only as a GitHub environment secret, and the environments only accept deploys from `main`.
- The backup's storage key can delete old backups. Object versioning or a retention lock on the
  bucket protects against a broken-in server; the guide asks for it.
- Photos are not in the database backup. The storage provider's durability and versioning cover them.
