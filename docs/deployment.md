# Setting up a server

For staging and production alike (ADR 0025). You need: a server, a domain name, an SMTP service and
S3-compatible storage. Never put a secret in the repository, a chat or a ticket.

## 1. Server
Ubuntu LTS, 2 CPUs, 4 GB memory, 40 GB disk. As root:

1. Turn on automatic security updates, and allow SSH by key only (no passwords, no root login).
2. Open only ports 22, 80 and 443 (443 for TCP and UDP) in the provider's firewall. Docker bypasses
   `ufw`, so use the provider's.
3. Install Docker Engine with the Compose plugin from Docker's own repository.
4. Create the deploy user and its folder:

   ```bash
   adduser --disabled-password --gecos "" deploy && usermod -aG docker deploy
   install -d -o deploy -g deploy -m 750 /opt/agentshelf
   ```

5. Remove images older than two weeks every Sunday (this server runs nothing else):

   ```bash
   echo '0 4 * * 0 root docker image prune --all --force --filter until=336h' > /etc/cron.d/docker-prune
   ```

Point the domain's DNS record at the server.

## 2. Storage and backup key
- One **private** bucket for backups, with an access key that can only use this bucket. Turn on object
  versioning or a retention lock, so a broken-in server can't destroy old backups.
- For photos: one private and one public bucket. The public one needs an address on another domain
  than the app (ADR 0021).
- On your own computer, make the backup key pair with `age-keygen -o agentshelf-backup.key` (from
  https://age-encryption.org). Keep the file in your password manager. **Without it no backup can be
  read.** Only the public key (`age1...`) goes on the server.

## 3. Settings
Copy `infra/deploy/.env.example` to `/opt/agentshelf/.env` as the `deploy` user, fill it in, and run
`chmod 600 /opt/agentshelf/.env`. `POSTGRES_PASSWORD` only takes effect when the database is first
created; change it later with `ALTER ROLE`.

If the images in GitHub's registry are private, log in once on the server as `deploy`:
`docker login ghcr.io`, with a token that can only read packages.

## 4. GitHub
In the repository settings, create the environments `staging` and `production`. For both, allow
deployments from `main` only. For `production`, add yourself as a required reviewer.

| Kind | Name | Value |
|---|---|---|
| Environment secret | `DEPLOY_SSH_KEY` | Private key of a new SSH key pair; the public one goes in the deploy user's `authorized_keys` |
| Environment variable | `DEPLOY_HOST` | The server's address |
| Environment variable | `DEPLOY_KNOWN_HOSTS` | Output of `ssh-keyscan <address>`, compared with the key shown on the server's console |
| Environment variable | `APP_URL` | For example `https://staging.example.com` |
| Repository variable | `STAGING_ENABLED` | `true`: from now on every green push to `main` is deployed to staging |

Production: Actions → Deploy → Run workflow, with the full SHA of a commit that ran on staging.

## Daily use
On the server, in `/opt/agentshelf`, first run `export IMAGE_TAG=$(cat .deployed)`.

- State and logs: `docker compose ps`, `docker compose logs --tail 100 backend`
- Go back to an older version: `./deploy.sh <SHA>`
- Backups: `docker compose run --rm backup list`, or `... backup now` for an extra one. The `backup`
  service turns unhealthy when the last one is older than 12 hours.

## Restoring a backup
Practise this on staging once a quarter. CI also does it on every pull request.

1. Restore into a new database. Paste the private key when it waits, then press Ctrl-D:
   `docker compose run --rm -T backup restore latest agentshelf_restored`
   (or a name from `backup list` instead of `latest`).
2. Set `POSTGRES_DB=agentshelf_restored` in `.env` and run `./deploy.sh $IMAGE_TAG`. The app and the
   backups now use the restored database. The old one is still there.
3. Check the app, then drop the old database when you are sure.

On a new server: do steps 1 to 3 of the setup, deploy once, then restore as above.
