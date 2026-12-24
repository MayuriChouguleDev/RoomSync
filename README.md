# RoomSync — Cloud edition (v2.0)

A full-stack, responsive flatmate discovery marketplace for India. A Java Spring Boot REST API and React UI handle accounts, listings, conversations, moderation and subscriptions; Java scores shared preferences and an optional Python model remains available for comparison; PostgreSQL persists cloud data.

**Status:** private evaluation build, not a verified production launch. No actual cloud resources, merchant account, paid charges or identity-provider integration are provisioned by this source package.

## Current build

Build the frontend before packaging Java. Generated bundles and runtime jars are excluded from Git. The app includes Leaflet discovery, GPS radius filtering, visits, WebRTC calls and temporary location sharing. See [launch operations](LAUNCH.md) and [test results](TEST_REPORT.md).

## Features

- Register with consent, sign in, complete a lifestyle profile; separate fictional guest demo.
- Search by name, city/locality and budget; rank eligible candidates with configurable weights, save favourites and send connection requests.
- Create invitation-only flatmate groups, compare budgets and share group messages. Chat privately after mutual acceptance, report/block accounts, draft household rules.
- Browse listings, create listings and upload JPEG/PNG photos. Actual user listings require moderation.
- Admin role: dashboard metrics, account state, listing review, report resolution and audit history. Admin password is a secret, never a built-in public credential.
- Free, Plus (₹199/month), Pro (₹399/month) tiers; active listing limits 1, 3 and 8. Premium exposure is separate from compatibility ranking. Safety and basic matching remain available for free. Razorpay hosted subscription checkout, signature-validated webhooks and cancellation logic; disabled unless configured for test mode. Demo subscriptions are mock upgrades only.
- Mandatory production email verification and password-reset delivery with Resend. Email verification is not government-ID verification.
- PostgreSQL via JDBC/HikariCP, H2 only for local development, HTTP-only sessions, password hashing, CSRF tokens, origin checks, moderation and rate limits.

## Run on your PC in VS Code (Windows)

1. Install JDK 21, Maven, Node 22 and Python 3.
2. Read [database setup and recovery](DATABASE.md) before opening an existing database. Unversioned databases require an explicit migration rehearsal.
3. In PowerShell, use a fresh local database for development.

   ```powershell
   Set-Location frontend
   npm.cmd ci
   npm.cmd run build
   Set-Location ..
   mvn package
   $env:DB_JDBC_URL = 'jdbc:h2:file:./data/new-dev;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE'
   python run_local.py
   ```

4. Visit http://localhost:8080. To explore sample profiles separately, start in a fresh shell with ROOMSYNC_ENV=demo and no admin or mail settings. The launcher uses an in-memory database in demo mode.
5. For your own local administrator, set a unique email and a strong new password (at least 12 characters) in the terminal environment before starting. Do not paste actual passwords into messages or commit them to Git. Example placeholders:

   ```powershell
   $env:ADMIN_EMAIL = "admin@example.invalid"
   $env:ADMIN_PASSWORD = "<your-unique-strong-password>"
   .\run.bat
   ```

   Use those credentials on the normal sign-in form; the administrator navigation appears for the ADMIN role. The bootstrap administrator is created only if not already present. Changing the environment variable does not rotate an existing admin password.

Optional: install scikit-learn with `python -m pip install -r ml-service/requirements.txt`. The Python service automatically uses sklearn when available, otherwise the equivalent lightweight nearest-neighbour algorithm (suitable for free hosting).

## Deployment configuration

Both Render blueprints are for a dedicated fictional demo only. They disable account registration and admin provisioning. Keep production data separate. See [deployment requirements](DATABASE.md) for production settings. Do not provision infrastructure or publish the app without approval.

### PostgreSQL locally through Docker (optional)

Copy `.env.example` to `.env` and replace placeholders with unique credentials. Install Docker, then:

```sh
docker compose up --build
```

Open http://localhost:8080. Docker Compose uses a persistent PostgreSQL volume. `docker compose down -v` **deletes that local database**, so do not run it unless intentional.

### Payment configuration (Razorpay TEST only)

Until credentials are configured, registered users can see the pricing UI but the real test checkout returns "not configured"; the guest demo can simulate the three plans without external payment. Use the **test-mode** Razorpay dashboard to create monthly INR plans for ₹199 and ₹399, with interval 1. Add the following as private environment variables on the host and redeploy:

| Variable | Meaning |
|---|---|
| BILLING_MODE | test |
| RAZORPAY_KEY_ID | test key ID beginning `rzp_test_` |
| RAZORPAY_KEY_SECRET | test secret |
| RAZORPAY_PLUS_PLAN_ID | test plan ID for ₹199 monthly |
| RAZORPAY_PRO_PLAN_ID | test plan ID for ₹399 monthly |
| RAZORPAY_WEBHOOK_SECRET | unique secret you create when setting up webhook |

Webhook URL: `https://<assigned-host>/api/billing/webhook`. Subscribe to the available subscription lifecycle events (including authenticated, activated, charged, pending, halted, paused, resumed, completed, cancelled, updated). App validates provider signatures, checks provider plan/prices and status before granting entitlements, and tracks processed events. Test a full success, failure, duplicate-event and cancellation lifecycle with official test instruments before representing the payment flow as working. No card details are collected or stored by RoomSync. Do not switch to live billing until merchant approval, taxation, legal policy review and operational testing are complete.

[Razorpay subscriptions](https://razorpay.com/docs/payments/subscriptions/), [webhooks](https://razorpay.com/docs/webhooks/).

### Email configuration

Use `RESEND_API_KEY` and `MAIL_FROM` (a verified sender/domain) for verification and password reset. Set `REQUIRE_EMAIL_VERIFICATION=true` after testing delivery. Set `CONTACT_EMAIL` to your public support address. The demo Blueprint disables mandatory verification because no mail credentials are provided. For public launch turn `DEMO_ENABLED=false` and enable verified email.

## Engineering guide

- [Requirements, use cases and diagrams](ARCHITECTURE.md)
- [Matching rules and evidence thresholds](MATCHING.md)
- [REST and socket contracts](API_DOCUMENTATION.md)
- [Vacancies](VACANCIES.md) and [data recovery](DATABASE.md)
- [Security review](SECURITY.md) and [deployment](DEPLOYMENT.md)
- [Test evidence](TEST_REPORT.md) and [interview practice](INTERVIEW_GUIDE.md)

Save and confirm lifestyle preferences before comparing scores. To form a group, first establish a mutual connection. In Groups, create a household and invite that connection. Invitees can join or decline from their Groups page. Members see each other's individual and combined budgets. Invitations are rechecked against current capacity and compatibility. Use Refresh to retrieve new invitations.

The Java engine is authoritative. The Python code is retained for experiments. Migrations under src/main/resources/db define the active schema. Sessions and socket registrations are in memory.

## Source development and tests

- Frontend: `frontend/src/main.jsx`, `marketplace.jsx`, `styles.css` (React/Vite).
- Spring: `src/main/java/com/roomsync`. Maven build: `cd frontend && npm ci && npm run build`, then return to root and `mvn clean package`. JDK 21, Maven, Node 22 required.
- Python core: `ml-service/model.py`; `python -m unittest discover -s ml-service -p "test_*.py"`.
- `tests/cloud_smoke.py` tests core flows against a running server. Use a disposable DB and test-only administrator, never a production database. Set ROOMSYNC_TEST_URL, ADMIN_EMAIL and ADMIN_PASSWORD in your test terminal before running.

## Before production

This is a student/demo MVP, not an independently security-audited or legally approved system. Before onboarding real tenants: verify identity through a vetted service without retaining raw Aadhaar/ID documents, implement a process for listing ownership checks and in-person safety, validate accessibility and abuse protection, commission security review and load testing, review the privacy/terms draft (/legal.html) with the actual operator, implement account data export/deletion and retention controls, configure transactional email, validate Razorpay end-to-end, schedule backup and restore drills, remote object storage for photo scale, persistent sessions/rate limiting and monitoring. Use persistent production DB hosting. Avoid presenting compatibility as a guarantee. No booking, deposit collection, legal lease e-signing or payment escrow is provided.


## Current acceptance results

See [the implementation record](IMPLEMENTATION_PLAN.md) for tests, limitations and the next phase. The legacy smoke scripts predate the separate demo environment. Use tests/vacancy_browser.py for the current workflow.
