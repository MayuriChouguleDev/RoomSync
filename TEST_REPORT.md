# Implementation and verification report ? 24 December 2026

## Earlier baseline results (see latest evidence below)

| Run | Observed result |
|---|---|
| Pre-change Maven baseline | 16 passed with H2, 16 passed with PostgreSQL-backed WorkflowTest |
| Final Maven, H2 | 22 passed, zero skipped or failed, 18.142 s |
| Final Maven, PostgreSQL 18.4 | 22 passed, zero skipped or failed, 13.485 s |
| Python model tests | 3 passed via python -m unittest in ml-service |
| Vite | 1,583 modules, JS 289.16 kB, CSS 41.05 kB. Executable jar packaged and run |
| Headless Chrome | 1440 px tenant, 1280 px reviewer, 390 px seeker. Separate contexts, isolated H2. Passed |
| Private outbox | Issuance, resend suppression, protected access, verification, reset, login with new password, session invalidation and used-link rejection passed |
| Docker | Multi-stage build succeeded. Compose database and app healthy. Container UID 999. Health returned ok before and after app restart |
| kind | Local Kubernetes 1.34.0, PostgreSQL 16, PVC bound, both pods ready. Rolling update succeeded. Health via Service returned ok and demo login returned guest=true |

The two Java runs share tests. Only the nine WorkflowTest methods switch database engines. The other tests cover the engine (6), photo authorization (4), production settings (1), demo isolation (1) and Mockito billing transitions (1). Local Maven used Java 25 with release 21. Docker used Java 21. The Linux image was tested before the final test-only assertions were added. GitHub Actions was configured but not executed remotely.

## Acceptance coverage

- Registration, login session rotation, invalid CSRF and origin, admin boundaries, verification token replay, suspension epoch behaviour and stale sessions.
- Score symmetry for eligibility, conflicts, weighting, sparse answers, ignored demographics, discovery opt-out and unauthorized mandatory fields.
- Group invitations, duplicate prevention, unjoined chat denial, last-place contention, combined budget, compatibility, rejection, removal and departure. Two executor tasks produced one success and one conflict.
- Private conversation acceptance, blocked users, unread counts, read authorization, cursor pagination and nonparticipant denial.
- Gallery replacement and rollback, private mounted mirror readback and clearing, listing ownership, concurrent quota, approval, search, count increment, pause, reopen, filling and deletion. Profile review rejects non-admin decisions and repeated approval.
- Local HMAC receipt verification, malformed signature rejection, independent receipt visibility, duplicate valid webhook with one mocked provider fetch, entitlement expiry and mocked renewal, cancellation and halted transitions. No external checkout or financial transaction occurred.
- Playwright exercised profile confirmation, two photos, amenities, moderation, filtering, compatibility details, connection, both message directions, WebSocket refresh-only frames, filled listing disappearance, group invitation, acceptance, group chat and removal. Browser widths are emulated. No physical devices or full accessibility audit.

## Database evidence

Flyway applied V1 through V8 on H2 and V1 through V9 on PostgreSQL. Rerunning Maven verified the PostgreSQL checksums against an existing disposable schema. pg_dump custom format and pg_restore --single-transaction into separate rs_verify9 matched 104 synthetic accounts, 6 household messages, 32 private messages, 3 receipts and version 9 at drill time. These counts predate subsequent test runs. No existing user database was opened for testing.

tests/plans.sql generated 10,000 profiles, 10,000 rooms and 50,000 messages in a rollback transaction. Single EXPLAIN ANALYZE samples in milliseconds on PostgreSQL 18.4 follow.

| Query | Before V9 | After V9 | Observed plan after |
|---|---:|---:|---|
| Case-insensitive area, budget, visibility | 5.491 | 0.646 | Bitmap index scan on idx_area_lower_budget |
| 250 approved rooms, rent cap | 0.128 | 0.126 | Backward primary key scan |
| 50 messages before cursor | 0.190 | 0.347 | Backward primary key scan |

These are isolated query samples, with all synthetic messages in one thread. They do not measure API latency, sustained throughput or production percentiles. No improvement is claimed for messages.

## Issues found and fixed

- Uniform Python factor layout conflicted with optional dimensions. Java now supplies consistent weighted explanations.
- Stored mandatory text needed conversion to an array in the React save path. The browser regression exposed this.
- The installed Mockito inline implementation could not redefine the local Java 25 classes. Test-only subclass mocking resolved it.
- The original kind multi-platform import lacked a digest. A single-platform archive loaded successfully. Initial application pods restarted while PostgreSQL initialized. A readiness init container was added and the replacement pod had no restarts.
- Browser tests use role-specific controls to distinguish the preference selector from the mandatory checkbox.

## Reproduce

Build frontend and package as described in DEPLOYMENT.md. Run mvn test with RS_TEST_PASSWORD unset for H2. For the second run use only rs_test and rs_check at 127.0.0.1 port 15483 and set RS_TEST_PASSWORD in the test environment. Run python tests/dev_mail.py and python tests/vacancy_browser.py after installing Playwright and Google Chrome. Run Python comparisons in ml-service. Test data is synthetic. All temporary database and cluster services were stopped after verification.

## Remaining gates

Follow SECURITY.md and IMPLEMENTATION_PLAN.md. External Resend, Razorpay, remote object storage, live deployment, hardware, Git history and provider tier availability are unverified. Full coverage of every form, multi-node delivery, large concurrent loads and signed-provider end-to-end checkout remain pending.

## 24 December local and CI evidence

A separate Chrome process for the 390 px seeker and desktop contexts for tenant and reviewer exercised moderated uploads, facilities, proximity, map to gallery, compatibility, accept, bidirectional chat, audio, decoded remote video, mute and camera controls, live coordinate changes, snapshot and stop, visit acceptance, address grant and revocation, filled listing and group chat. Test devices and coordinates were synthetic. The app and transport were real. Street tile requests were blocked. Earlier local repeats had intermittent video setup and frame timeouts. The first GitHub browser job passed.

The initial Spring Boot 3.5.16 build passed 23 H2 and 23 PostGIS tests and three Python tests. Local mail verified issuance, throttling, verification, reset, revocation and replay. Docker built locally. The first [remote run](https://github.com/MayuriChouguleDev/RoomSync/actions/runs/51616140006) passed through Docker build and failed the Trivy gate. Both fetched Git commits and staged changes were scanned with Gitleaks. No findings were reported.

Six independent H2 sessions completed 3,994 empty-list reads over 60 seconds with 26.54 ms p95 using tests/load_local.py. This does not measure populated PostgreSQL throughput. A custom pg_dump archive restored into a second disposable database using pg_restore --single-transaction --exit-on-error. Both had PostGIS 3.4, six rooms, three visits and seven GiST indexes across all schemas. No production recovery claim is made.

Outstanding tests include physical devices, denial and recovery across mobile operating systems, cross-network relay, external mail, managed media retrieval, payment checkout and webhook delivery, real tile access, monitoring alerts, sustained populated load, full-screen accessibility and verified erasure.

## Dependency remediation

After the first scan the project moved to Spring Boot 4.2.1, Jackson 3 and Tomcat 11 while preserving servlet authentication. Local H2 and PostGIS runs each passed 23 tests. Ten WorkflowTest methods use the selected database. Local mailbox verification passed again. The [second workflow](https://github.com/MayuriChouguleDev/RoomSync/actions/runs/51617541606) detected low room text contrast on Linux that Windows did not flag. The room text was darkened. Image scanning now runs independently of browser QA. A local Trivy run timed out downloading the Java analysis database. Use the remote scan result for the tested commit.

## Release candidate evidence

[GitHub Actions run 51617948587](https://github.com/MayuriChouguleDev/RoomSync/actions/runs/51617948587) passed both jobs on 4610465. This covers the React build and npm audit, H2 package, PostGIS integration tests, Python tests, Chrome workflow, local email and Docker build. The Trivy HIGH/CRITICAL table reported zero findings for Ubuntu and app/roomsync.jar. No severity exemption was added. This is a point-in-time dependency result.

The local test now feeds Chrome a deterministic moving luminance pattern and checks actual incoming audio tracks and decoded video dimensions in both processes. Two consecutive local runs passed after the fixture change, followed by an expanded run asserting all ten included facilities in the mobile-sized detail view. Browser regression checks include denied GPS, a literal HTML payload, a SQL-like search string, HTTP 429, and axe WCAG 2.0/2.1 A and AA checks on room details and desktop conversation. No violations were reported in these two samples. This is partial coverage. Synthetic inputs cannot establish physical device or carrier reliability.

Gitleaks scanned five commits through 4610465 with no findings. The PostGIS catalog contained rooms_nearby. The disposable test container and its generated password were removed. No external deployment or provider validation was performed.
