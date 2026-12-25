# Local deployment and rollback

## Developer mode

Use the [README](README.md) source build. Build frontend first, then Maven, then run the executable jar. Use a fresh shell without real credentials for demos. This PowerShell example starts only a disposable loopback instance. It never opens the original H2 database.

```powershell
Set-Location frontend
npm.cmd ci
npm.cmd run build
Set-Location ..
mvn package
$env:ROOMSYNC_ENV = 'demo'
python run_local.py
```

Visit http://localhost:8080 and use Try demo. This environment accepts fictional guest data only. For normal multi-user development use a fresh database and development environment as described in DATABASE.md. For a private test outbox use development, DB_JDBC_URL=jdbc:h2:mem:local;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE, BIND_ADDRESS=127.0.0.1, DEV_MAILBOX=true and REQUIRE_EMAIL_VERIFICATION=true. Local letters under data/dev-mail contain bearer links. Remove test letters after use. tests/dev_mail.py performs this exercise in a temporary directory.

## Docker Compose

Use a fresh project name. Copy .env.example to an ignored .env and set unique DB_PASSWORD, ADMIN_EMAIL and ADMIN_PASSWORD. Set BILLING_MODE=disabled. LOCAL_PORT defaults to 8080. Compose uses PostgreSQL 16, a named volume, the roomsync:local image and loopback publication. Dockerfile runs Vite, Maven tests and a non-root runtime. The container entrypoint derives the database URL and runs Java and Python. The historical Python process remains packaged even though Java handles scoring.

```powershell
docker compose -p roomsynclab up --build --wait
docker compose -p roomsynclab ps
Invoke-RestMethod http://localhost:8080/api/health
docker compose -p roomsynclab restart app
docker compose -p roomsynclab down
```

Stopping without -v preserves data. Do not reuse a demo volume for normal accounts.

## Optional local Kubernetes

Use Docker Desktop, kubectl and kind. Keep a separate kubeconfig. Set an ignored k8s/private.env containing a single DB_PASSWORD entry generated for this installation. Do not rotate it without coordinating the existing PostgreSQL volume. Kustomize renders a Secret. Avoid printing the rendered document in logs.

```powershell
docker build -t roomsync:local .
$env:KUBECONFIG = Join-Path $PWD 'target/lab.kubeconfig'
kind create cluster --name roomsynclab --kubeconfig $env:KUBECONFIG
docker image save --platform linux/amd64 roomsync:local -o target/lab.tar
kind load image-archive target/lab.tar --name roomsynclab
kubectl config current-context
# Continue only when this is kind-roomsynclab
kubectl apply -k k8s
kubectl rollout status deployment/roomsync
kubectl get pods,pvc
kubectl port-forward service/roomsync 18080:80 --address 127.0.0.1
```

Open http://127.0.0.1:18080. No ingress is needed. This example uses a disposable demo and an internal PostgreSQL Service. Select the appropriate image platform for non-amd64 machines. The init container waits for PostgreSQL. Readiness checks the database through /api/health. Liveness uses /api/public/config independently. Check logs and events on failure. Replica count is intentionally one. New replicas need external session state, socket routing, centralized limits and sufficient database connections. Local kind storage disappears if its cluster is deleted.

## CI and release gates

.github/workflows/verify.yml runs on push, pull request or manual dispatch. It runs a Vite build, Java packaging, PostgreSQL workflow tests, Python comparisons, Chrome workflow and Docker build. No registry push, repository change or automatic public deployment is configured. Validate the workflow on the actual Git remote when available.

Both Render templates are dedicated demos. For any future authorized hosting, confirm current provider price, retention, region and limits immediately before provisioning. No free-tier availability is assumed. For production configure ROOMSYNC_ENV=production, DB_JDBC_URL with verified TLS, DB_USERNAME, DB_PASSWORD, COOKIE_SECURE=true, PUBLIC_URL as HTTPS origin, DEMO_ENABLED=false, RESEND_API_KEY, MAIL_FROM and BILLING_MODE=disabled. Configure only trusted proxy headers. No test mailbox. Use private storage, backups and monitoring. Set pool size to fit the database budget. Verify secure cookies, socket upgrade, DNS, HTTPS, health, email and mobile flows in private staging. Test payments only with separate authorized test credentials.

Before release keep an immutable previous image and database recovery point. For a compatible schema, restore the previous image or use kubectl rollout undo with a previous immutable image revision. The local mutable tag is for practice only. For incompatible changes, stop writes and rehearse the separate restore procedure in DATABASE.md. Never overwrite the original database.

## Private staging gate and recovery

Use [provider setup](LAUNCH.md) with separate secrets. Enable PostGIS before V11. Build and scan an immutable image, record the digest and last good configuration, disable automatic deployment, restrict staging at the gateway and verify unauthorized requests from outside the gateway fail. No production data belongs on staging. Run the tenant flow, external mailbox, photo restart, relay, webhook and alert tests before considering promotion.

Before each release quiesce writes and snapshot the media volume. Use pg_dump -Fc against the source with protected libpq credentials, encrypt the archive, verify its checksum and store it off-host. Restore into a separate empty database created from template0 with pg_restore --exit-on-error --single-transaction. Compare migration checksums, counts, PostGIS index, photos and account isolation. Test restoration monthly. Set initial recovery targets of 24 hours of data and four hours of downtime, then measure both. Enable point-in-time recovery before accepting financial events.

For rollback stop traffic, preserve new records, revert to the last signed image digest only if schema-compatible, otherwise restore to a separate database and reconcile post-backup writes before switching. Verify sign-in, moderation, visits and revocations before reopening. Never overwrite the original database. Rotate compromised secrets and invalidate sessions. Obtain explicit approval before any public cutover or expense.

## Operator-controlled private pipeline

1. Review deploy/staging.yaml separately from the demo Blueprint. The pserv service has no public URL. In an approved workspace confirm the new names are unused, establish a private network in Singapore and approve charges first. The private PostgreSQL service stores authoritative photo bytes. No ephemeral filesystem is required.
2. Set up an existing trusted HTTPS identity gateway with tester allowlist and MFA on the same private network. Route only authenticated traffic to the service on port 10000, forward Origin and WebSocket upgrades, strip incoming forwarded headers and redact sensitive paths. Set PUBLIC_URL to that HTTPS origin. Deny all other paths at the gateway for unauthenticated users, including media and sockets. Do not create a public web fallback. A private gateway, certificate and invited accounts are prerequisites outside this Blueprint.
3. Enable PostGIS in the empty database before the first app migration. If already initialized, follow DATABASE.md for index repair. Verify Flyway history, rooms_nearby and SELECT postgis_version(). Leave ALLOW_LEGACY_BASELINE=false. Probe /api/health over the internal connection and authenticated gateway. Confirm readiness after restart, not just an open port. Configure provider log alerts and [managed database recovery](https://render.com/docs/postgresql-backups).
4. GitHub Actions tests and scans every push. Direct Render autodeploy is off. On a trusted operator computer fetch origin, review the exact revision and run python deploy/promote_staging.py FULL_SHA. This checks the branch ancestry and passing workflow without deploying. For an approved deployment only, set ROOMSYNC_PRIVATE_SERVICE_ID and ROOMSYNC_PRIVATE_DEPLOY_HOOK from that private service in the operator secret manager. Verify the destination in Render and repeat with --promote-private. The [deploy hook](https://render.com/docs/deploy-hooks) is a credential and must stay out of GitHub. Check revision and health in the dashboard. No hook was invoked during preparation.
5. Roll back by promoting the preceding reviewed green SHA after checking migration compatibility. After V12 maintain the cleanup worker until the queue drains. A rollback must never restore erased personal data. Quarantine any restored copy and reconcile every deletion since the snapshot before allowing access. If reconciliation cannot be proven, keep it offline and perform a forward repair instead.
