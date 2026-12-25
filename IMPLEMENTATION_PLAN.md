# RoomSync implementation plan · 24 December 2026

## Current release checkpoint

Local tenant acceptance reached listing closure with a mobile-sized seeker and separate reviewer. This includes Leaflet, PostGIS discovery, compatibility before acceptance, chat, WebRTC, live and one-time GPS, visit approval and revocation. Earlier inventories below describe prior milestones. Use TEST_REPORT.md for current evidence and LAUNCH.md for setup and costs.

The next phase is restricted staging. Verify real devices and independent networks, authenticated ingress, private storage recovery, mail, payment sandbox, tile quotas and alert delivery. Complete erasure, traffic and moderation reviews before any public decision. No public deployment is enabled by CI.

## Verified release candidate

Spring Boot 4.2.1 retains HTTP sessions. The local H2 and PostGIS suites each passed 23 tests. A Docker build, browser acceptance, local mail and dependency gates passed on [GitHub Actions](https://github.com/MayuriChouguleDev/RoomSync/actions/runs/51617948587). Trivy reported zero high or critical findings in the rebuilt image. Full application and infrastructure security sign-off remains open. The expanded local acceptance run confirmed ten facilities including wardrobe. See TEST_REPORT.md for test boundaries.

## Prior milestones

Keep the Spring Boot JDBC application and migrate React JSX to TypeScript incrementally. Keep the existing Java matching engine as a baseline before expanding Python dependencies. Each phase requires passing regression tests and its own acceptance checks before the next starts.

```mermaid
flowchart LR
  Browser[React / Vite] -->|HTTP session + CSRF| Spring[Spring Boot REST and static files]
  Spring -->|JDBC| DB[(H2 local or PostgreSQL)]
  Spring --> ML[Python matching service]
  Spring --> External[Optional email and billing]
```

## Original roadmap (historical, superseded by the advanced delivery below)

1. **Account and data protection.** Implemented and tested locally. Keep cookie-based sessions. No JWT migration planned. See verification notes below.
2. **Tenant vacancies.** Core workflow implemented and tested locally. Private database storage is used for the gallery. Remote object storage remains a scaling task.
3. **Flatmates.** Separate hard constraints from scored answers. Test missing information, explanations, ranking, saves, mutual requests and group membership.
4. **Geography.** Add PostGIS indexes, approximate pins, Leaflet clusters, consent and manual fallback. Test radius boundaries and address redaction. Review tile terms and scope browser permissions before enabling GPS.
5. **Chat.** Preserve historical messages. Add conversation membership, authenticated WebSockets, receipts, attachments and notifications. Test revoked access on open sockets and history pagination.
6. **Calls and location.** Require mutual consent, configure TURN and narrow browser permission headers. Test reconnects across networks, manual stop and server-side expiry at 15/30/60 minutes including deletion.
7. **Visits and moderation.** Test scheduling conflicts, explicit address grants, cancellation, owner controls, consent, export, deletion and audited admin actions.
8. **Billing.** Review existing checkout and webhook code. Map existing plans without losing entitlements. Test Razorpay sandbox signatures, replay, expiry and reconciliation. Keep live billing disabled.
9. **Release validation.** Automate JUnit, PostgreSQL, Playwright mobile and desktop, accessibility, dependency and secret scans, failure and load tests. Publish OpenAPI, security findings and test evidence.
10. **Private staging.** Verify Docker assets, TLS, health, monitoring, restore and rollback. Document setup, operations, user flows, estimated storage and relay costs, legal review and launch gates. Require approval for public deployment, paid services, destructive migrations or changes to real data.

## Delivery record, 24 December 2026

### Phase 1

- Added cookie-only 30-minute sessions, fresh login session and CSRF token, epoch revocation, stricter origins, cross-site checks and production verification gates. Browser permissions allow same-origin prompts for microphone, camera and location. No capture or tracking starts.
- Production startup requires secure cookies, HTTPS origin, mail configuration, PostgreSQL and demo disabled. An unverified account can inspect its own status, resend a link or log out. A failed verification send returns an error. Demo registration and regular login are disabled. The local demo uses a separate volatile database.
- Added Flyway migrations with automatic baselining off. Removed per-row queries for listing blocks, featured plans and conversation details. History now supports a before cursor. Listing responses use selected columns and withhold review notes from other members.
- Added a favicon, rebuilt Vite assets, fixed executable packaging and updated both Render demo templates and the Docker build. Use the executable jar with the -exec suffix. See [setup, migration and recovery](DATABASE.md).
- Phase 1 gate passed on both databases with 11 tests before adding the vacancy schema. Isolated PostgreSQL V1 dump and restore matched 5 accounts, 2 messages and version 1.

### Phase 2

- V2 preserves legacy photographs and copies them into ordered galleries. Existing listings have an unspecified source until edited. Existing inactive vacancies map to paused. No real database was migrated.
- Multiple intentions, tenant and owner labels, costs, furnishing, occupancy, availability, rules, included and paid facilities, preferences, private gallery, listing filters and lifecycle controls are implemented. See [member guide and API](VACANCIES.md).
- Gallery updates are transactional and re-encode accepted images to JPEG. The text save and gallery upload are separate requests. If upload fails, the editor retains the saved id for a retry. Listings require moderation after changes. Deletion is logical and prevents further access through listing and photo routes.
- Compatibility shows shared answers, differences and a budget check based on rent plus maintenance. No vacancy percentage is inferred from unanswered fields.

### Evidence and reproduction

- React production build passed. Spring Boot packaged the UI and served it in headless Chrome. Local Java runtime was JDK 25 with the Java 21 project target.
- Maven in-memory H2 run passed 16 tests. The PostgreSQL run also passed all 16 tests, including six workflow tests. It uses the same test classes with WorkflowTest pointed at PostgreSQL. Other tests retain isolated H2 fixtures or run without a database.
- Run `mvn test` for H2. For PostgreSQL create an empty disposable database rs_check for rs_test on 127.0.0.1 port 15483, set RS_TEST_PASSWORD in the test shell and run `mvn test`. Never point these tests at existing account data. Each run adds synthetic fixtures.
- [WorkflowTest](src/test/java/com/roomsync/WorkflowTest.java) exercises tenant, seeker and reviewer accounts. It checks registration, login rotation, logout, origin and CSRF rejection, stale sessions, token consumption and replay, admin denial, blocking, pagination, two simultaneous quota requests and the vacancy workflow. Invalid uploads roll back. Unauthorized edit, deletion, status, photo and conversation access were denied.
- [Playwright workflow](tests/vacancy_browser.py) passed using the packaged jar with a fresh H2 database, separate Chrome contexts and widths 1440, 1280 and 390. The tenant uploaded two photos and selected Wi-Fi. The reviewer approved the listing. The seeker filtered by neighbourhood and facility, opened the gallery and compatibility details, and requested a connection. The tenant accepted, both exchanged messages, and marking filled removed the listing from search. Run `python tests/vacancy_browser.py` with Python Playwright and Google Chrome after packaging.
- Fixed a profile insert that failed on H2 after adding intentions, and the Windows jar rename failure. V2 PostgreSQL 18.4 backup and single-transaction restore matched 39 accounts, 18 messages, 5 listings, 5,144 photo bytes and schema version 2 at drill time.

### Earlier release gates (see current results below)

- Email token verification and production settings were tested locally. External email delivery, real HTTPS proxy behaviour, device permissions, physical phones, Docker execution and cloud deployment remain unverified.
- Flyway warns that PostgreSQL 18.4 and H2 2.3.232 exceed its tested versions. Use a supported PostgreSQL version or validate a Flyway upgrade before launch. Rehearse any legacy migration on a backup first. Storage must accommodate the copy of old gallery bytes.
- The two fetched main commits passed Gitleaks. No public deployment, paid service or live payment was activated. Run a full history and dependency scan before release.
- Session state and rate limits are per process. Plan shared infrastructure before scaling horizontally. Remote photo storage, data retention and external mail monitoring remain open. The current profile editor retains legacy defaults. Listing source and household information are self-declared.
- The next development phase at that checkpoint was Phase 3. Separate hard constraints from scored preferences, track unanswered profile fields, validate ranking explanations and implement group formation.

## Advanced delivery order

3. Verify baseline, replace score overrides with explainable weighted comparison and test eligibility, missing answers and ordering.
4. Add invitation-only groups, serialize membership decisions and verify privacy, capacity and group budgets.
5-8. Test messaging, trust, owner and billing controls, local mail and media safeguards before enabling any provider.
9-11. Exercise migrations, query plans, restore, mobile flows and regression tests.
12-14. Validate local packaging, prepare optional orchestration and CI, record evidence and placement exercises. No external publication.

## Advanced implementation report ? 24 December 2026

The user?s advanced brief renumbered phases 3 to 14. This section is current. [Test report](TEST_REPORT.md) contains reproduction commands, measured plans, failures, fixes and limitations. [Interview guide](INTERVIEW_GUIDE.md) distinguishes existing code, additions and exercises.

| Phase | Status | Delivery and limitations |
|---|---|---|
| 3 Matching | Locally verified | MatchEngine, Preferences.jsx, V3. Mandatory filters, weights, consent to compare, category details and sparse-result handling. Java ranks a capped candidate set. Python retained offline. |
| 4 Groups | Locally verified core | GroupController, Groups.jsx, V4. Mutual-connection invites, accept, decline, leader rights, limits, departure, budgets and chat. Group updates use refresh and polling. |
| 5 Trust and communication | Locally verified core | InboxSocket, ApiController, V5. Private REST messages with WebSocket hints, unread/read, inbox search, discovery opt-out. Existing block/report controls. WebRTC now runs through PrivateChannel. No identity document collection. |
| 6 Portals | Integrated | AdminController, marketplace.jsx, V6. Audited profile content review, duplicate warning, listing engagement. Owners use My listings. No identity proof or independent fraud validation. |
| 7 Billing | Local tests only | BillingController, BillingService, V7. Test-only checkout guard, receipt ownership, webhook replay and expiry. The hosted redirect has no automated browser callback integration with the new confirmation endpoint. Provider test-account exercise outstanding. |
| 8 Email and storage | Local verification | CloudSettings, EmailService, RoomPhotoController, PhotoObjects, V8. Private dev mailbox and optional mounted object mirror. External delivery, historical backfill and cloud storage unverified. |
| 9 Data and performance | Local drill passed | V9, tests/plans.sql. Separate restore, migration validation and index measurements. Vendor support warnings remain. |
| 10 UX | Core paths exercised | main.jsx, vacancies.css, Preferences.jsx and Groups.jsx. Search skeleton, focus styling, preferences, chat notifications and responsive controls. Full route and accessibility audit pending. |
| 11 Automation | Local suites passed | WorkflowTest, MatchEngineTest, BillingTest, test-only Mockito config, tests/dev_mail.py and tests/vacancy_browser.py. |
| 12 Containers | Locally verified | compose.yaml, k8s/local.yaml and kustomization.yaml. Docker Desktop, kind, internal Services, persistent claim, startup guard, restart and rolling update tested. No ingress or shared-state scaling. |
| 13 CI and deployment | Prepared | .github/workflows/verify.yml, .gitignore and .dockerignore. Existing Render configurations reviewed. GitHub Actions now runs on the approved feature branch. No resource provisioning or public deployment. |
| 14 Documentation | Delivered | README, DATABASE, VACANCIES, MATCHING, ARCHITECTURE, API_DOCUMENTATION, SECURITY, TEST_REPORT, DEPLOYMENT and INTERVIEW_GUIDE. |

Other modified paths include pom.xml, application.properties, .env.example, frontend/vite.config.js, regenerated static assets, RoomPhotoAccessTest and DemoTest. This inventory is based on workspace changes rather than a Git diff.

### Next work by severity

1. **Release blockers.** Verify actual repository history and dependency safety, external transactional delivery, production secrets and proxy behaviour. Obtain legal and security review, validate retention, private storage and recovery, and keep public deployment and paid services gated.
2. **High.** Connect and test the hosted billing callback in an approved test environment before offering paid plans. Validate webhook delivery and provider reconciliation. Review account abuse and moderation races. Establish shared sessions and distributed socket routing before horizontal scaling.
3. **Medium.** Broaden accessibility and physical device coverage, implement full message text search, batch group queries, test aim-specific compatibility datasets, migrate legacy images only after checksum verification and add automated storage reconciliation.
4. **Required.** Verify calls over the production relay and physical device location permissions before release.

## 25 December release candidate

Permanent deletion, durable media retirement, AWS S3 mirror configuration, locality lookup and private staging preparation are implemented. See TEST_REPORT.md for the two-account workflow and physical test boundaries. The next phase requires an approved private hosting budget, identity gateway, provider configuration and physical relay tests. Review backup erasure, moderation holds and provider retention before handling real users. Main and public deployment remain gated.
