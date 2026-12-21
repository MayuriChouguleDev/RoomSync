# RoomSync — Cloud edition (v2.0)

A full-stack, responsive flatmate discovery marketplace for India. A Java Spring Boot REST API and React UI handle accounts, listings, conversations, moderation and subscriptions; a private Python nearest-neighbour ranking service explains lifestyle compatibility; PostgreSQL persists cloud data.

**Status:** hosting-ready student/demo release, not a verified production launch. No actual cloud resources, merchant account, paid charges or identity-provider integration are provisioned by this source package.

## Features

- Register with consent, sign in, complete a lifestyle profile; separate fictional guest demo.
- Search by name, city/locality and budget; rank suitable candidates with explainable lifestyle compatibility, save favourites and send connection requests.
- Chat only after mutual acceptance; report/block accounts, draft household rules.
- Browse listings, create listings and upload JPEG/PNG photos. Actual user listings require moderation.
- Admin role: dashboard metrics, account state, listing review, report resolution and audit history. Admin password is a secret, never a built-in public credential.
- Free, Plus (₹199/month), Pro (₹399/month) tiers; active listing limits 1, 3 and 8. Premium exposure is separate from compatibility ranking. Safety and basic matching remain available for free. Razorpay hosted subscription checkout, signature-validated webhooks and cancellation logic; test mode by default. Demo subscriptions are mock upgrades only.
- Optional email verification and password-reset delivery with Resend. Email verification is not government-ID verification.
- PostgreSQL via JDBC/HikariCP, H2 only for local development, HTTP-only sessions, password hashing, CSRF tokens, origin checks, moderation and rate limits.

## Run on your PC in VS Code (Windows)

1. Extract the ZIP, open the **RoomSyncCloud** folder in VS Code.
2. Install **JDK 21** and **Python 3**; verify `java -version` and `python --version` in the VS Code terminal.
3. In PowerShell run:

   ```powershell
   .\run.bat
   ```

   On macOS/Linux use `bash run.sh` (or `python3 run_local.py`).
4. Visit **http://localhost:8080**. Browse the demo or make an account. The bundled Java artifacts and Python algorithm run without installing Node or downloading dependencies. Local H2 data is stored under `data/` and is **not** cloud data.
5. For your own local administrator, set a unique email and a strong new password (at least 12 characters) in the terminal environment before starting. Do not paste actual passwords into messages or commit them to Git. Example placeholders:

   ```powershell
   $env:ADMIN_EMAIL = "admin@example.invalid"
   $env:ADMIN_PASSWORD = "<your-unique-strong-password>"
   .\run.bat
   ```

   Use those credentials on the normal sign-in form; the administrator navigation appears for the ADMIN role. The bootstrap administrator is created only if not already present. Changing the environment variable does not rotate an existing admin password.

Optional: install scikit-learn with `python -m pip install -r ml-service/requirements.txt`. The Python service automatically uses sklearn when available, otherwise the equivalent lightweight nearest-neighbour algorithm (suitable for free hosting).

## Free cloud deployment (Render Blueprint)

**What you need:** your own free Render account, a GitHub/GitLab repository containing this source code, an email for your admin, and a unique strong admin password. Only authorize zero-cost resources; review all provider terms and the pricing shown in the console. The default Render free PostgreSQL database expires after 30 days, and the free web service can sleep after inactivity. This is appropriate for short interview/student demos, not for durable production customer data. Make a DB backup before expiry.

1. Make an empty GitHub repository (private is fine if Render has permission). Upload the **contents** of RoomSyncCloud so that `render.yaml`, `Dockerfile` and `pom.xml` are at its root. Do **not** upload `.env`, local database files, `frontend/node_modules`, passwords or provider credentials. The optional bundled `runtime/` is not needed by the source Docker build.
2. In Render choose **New → Blueprint**; connect the repository, select the Git branch, and use `render.yaml`. Review that both **roomsync-web** and **roomsync-db** are explicitly Free, in the same region. The blueprint provisions the private DB connection and a random ML token; it prompts for ADMIN_EMAIL, ADMIN_PASSWORD and CONTACT_EMAIL. Enter credentials in the provider's environment/secret settings only.
3. Deploy. Render builds the frontend, Java application and private Python service as one Docker web service. The app listens on Render's PORT and uses its managed HTTPS URL. PostgreSQL credentials are injected by the Blueprint. Check build logs then `https://<assigned-host>/api/health`. Open the assigned HTTPS website and sign in as admin.
4. Verify signup, match results and safety flow with disposable accounts. Use only realistic fictional demo information until privacy, email verification, ID verification and moderation procedures are ready.
5. To use a separate cloud PostgreSQL service (for example Neon): create your own provider DB, copy `deploy/render-neon.yaml` over `render.yaml` **before** deploying the blueprint. Supply `DB_JDBC_URL=jdbc:postgresql://<host>:5432/<database>?sslmode=require`, `DB_USERNAME`, `DB_PASSWORD` as secrets. Check that provider's current free quotas/retention and backup policies. No external provider is automatically provisioned by this variant.

Reference: [Render Blueprints](https://render.com/docs/blueprint-spec), [Render free services](https://render.com/docs/free), [Render Docker deploys](https://render.com/docs/docker).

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

## Architecture and matching algorithm

```text
Browser (React / Vite, responsive CSS)
                HTTPS
                   |
           Spring Boot REST API
          /                     \
PostgreSQL (cloud, persistent)   Python matching service (localhost only)
Users / profiles / favorites    Weighted nearest neighbours
Rooms / photos / conversations  Candidate factor vectors, not emails
Reports / admin audit / plans   sklearn optional or equivalent Python
          |
          +--- Razorpay test subscription API
          +--- optional Resend transactional email
```

The API first filters budget, location, account visibility, blocks and lifestyle constraints. Python computes a weighted Euclidean nearest-neighbour distance on lifestyle factor values and returns sorted matches; the score is an affinity index, not a probability of successful cohabitation. Java provides a deterministic fallback if Python is unavailable. There is **no supervised model trained on real flatmate outcomes**, and adding deep learning without representative labelled outcomes would not improve reliability. Future improvement: collect voluntary post-move feedback with consent and fair evaluation, then compare a learned ranking model against this baseline.

Main database tables: `accounts`, `profiles`, `favorites`, `connections`, `messages`, `rooms`, `room_images`, `agreements`, `blocks`, `reports`, `subscriptions`, `billing_events`, `moderation_audit`, `account_tokens`. See `src/main/resources/schema.sql` for the actual schema. Cloud data remains in the database when the web service restarts. Sessions are in memory and reset with deployments.

## Source development and tests

- Frontend: `frontend/src/main.jsx`, `marketplace.jsx`, `styles.css` (React/Vite).
- Spring: `src/main/java/com/roomsync`. Maven build: `cd frontend && npm ci && npm run build`, then return to root and `mvn clean package`. JDK 21, Maven, Node 22 required.
- Python core: `ml-service/model.py`; `python -m unittest discover -s ml-service -p "test_*.py"`.
- `tests/cloud_smoke.py` tests core flows against a running server. Use a disposable DB and test-only administrator, never a production database. Set ROOMSYNC_TEST_URL, ADMIN_EMAIL and ADMIN_PASSWORD in your test terminal before running.

## Before production

This is a student/demo MVP, not an independently security-audited or legally approved system. Before onboarding real tenants: verify identity through a vetted service without retaining raw Aadhaar/ID documents, implement a process for listing ownership checks and in-person safety, validate accessibility and abuse protection, commission security review and load testing, review the privacy/terms draft (/legal.html) with the actual operator, implement account data export/deletion and retention controls, configure transactional email, validate Razorpay end-to-end, add migration/backup/restore procedures, remote object storage for photo scale, persistent sessions/rate limiting and monitoring. Use persistent production DB hosting. Avoid presenting compatibility as a guarantee. No booking, deposit collection, legal lease e-signing or payment escrow is provided.


## Verification record for this delivery

- Java application compiled and frontend built; bundled runtime smoke tested against PostgreSQL 16.6 using the PostgreSQL JDBC driver.
- PostgreSQL integration smoke passed: nearest-neighbour ranking/search, demo data isolation, profile onboarding, chat acceptance, photo access/moderation, admin review/report resolution/suspension/audit, subscription limits, CSRF/origin protection, invalid webhook rejection and account deactivation.
- Chromium browser smoke passed: login, demo discovery and search, simulated Pro subscription, admin navigation and responsive layouts at 320, 390, 768 and 1440 pixels. Optional reproducible script: install Playwright/Chromium and run `tests/browser_smoke.py` after the integration test against a disposable database.
- Docker/Render image deployment and external email/payment-provider delivery have not been executed or validated with real cloud accounts. Use the launch checklist above before any real-user release.
- H2 local-development integration smoke also passed. Python model unit tests passed both with scikit-learn installed and with the lightweight standard-library path.
