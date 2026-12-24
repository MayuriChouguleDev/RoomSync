# RoomSync placement interview guide

## Opening answer

?I worked on a shared housing marketplace using React, Java Spring Boot, JDBC and PostgreSQL. The most interesting problems were explaining incomplete preference comparisons, enforcing membership under concurrent requests and keeping chat private. We use hard filters followed by a weighted average. Database row locks protect the last available place. A socket signals that something changed and REST rechecks access. I tested separate browser accounts and measured a PostgreSQL query before and after adding an index.?

Use this as a structure. Describe only work you can personally explain or demonstrate. See TEST_REPORT.md for what was actually run. Existing means inherited from phases 1 and 2. New means the advanced implementation. Future means a design discussion.

## 1. Core Java, OOP and matching ? new

**Problem.** An empty field must not earn a compatibility point. A household rule must not be cancelled out by a high score elsewhere.

**Walkthrough.** MatchEngine.compare receives two maps. It builds an allowlisted set of mandatory keys, rejects conflicts, collects Factor records and returns a Result. ApiController.matches orders eligible results with a Comparator. Preferences.jsx edits answers and confirmation. The algorithm uses Java records for transparent values, a HashSet for membership and a List for ordered explanations. Keys remain strings to match existing JDBC maps. Typed profile DTOs would catch misspellings at compile time.

**Questions**

- Why can 100% be misleading? It can describe only a few answered factors. The UI needs at least three shared lifestyle answers and shows the breakdown. It does not predict successful cohabitation.
- How does the formula work? For two illustrative factors with scores 100 and 40 and weights 3 and 1, the average is 85. If only the first is answered, the denominator is 3. The actual interface still suppresses sparse scores.
- Why records? Generated accessors, equality and hash codes reduce boilerplate. A record containing an ArrayList is only shallowly immutable. Use List.copyOf at the boundary for a defensive copy.
- Why Java instead of the Python model? ml-service/model.py compares same-length weighted vectors by Euclidean distance. Optional answers change the dimensions. Java supplies one deterministic explanation and score. There are no training labels for tenancy success.
- Complexity? With n candidates and k categories, scoring takes O(nk) and full sorting O(n log n). SQL limits the pool to 500 before ranking. It can therefore miss a globally better match.

**Exercise.** Extend MatchEngineTest with symmetry over 100 generated pairs, then test missing values, day 7 versus day 8 and strict criteria set by only one member. Compare the Java and Python ordering on complete, identically weighted fixtures.

## 2. Spring Boot, dependency injection and REST ? existing, extended

**Problem.** Many endpoints require the same access checks and safe error format.

**Walkthrough.** RoomSyncApplication starts component scanning. ApiController, AccountController and GroupController are REST controllers. Constructor injection supplies DbAccess, JdbcTemplate and services. ApiErrors maps ResponseStatusException to status and message. RequestGuard is a servlet filter. Spring Boot supplies server and serialization defaults. An explicit Servlet application would require more wiring. A larger product would move writes into typed services.

**Questions**

- What is inversion of control? Spring constructs objects and resolves collaborators. Constructor injection exposes requirements and lets tests supply substitutes.
- Why not keep the logged-in user in a controller field? Controllers are shared across requests. Resolve identity from each session into a method-local variable.
- What is the difference between 401, 403, 404 and 409? Missing authentication, forbidden operation, absent or concealed resource, and a conflict such as a full group.
- Does every exception become the application's JSON error? No. ApiErrors specifically handles ResponseStatusException. Unexpected failures follow Spring's default error path.
- Does calling a transactional method on this activate a new transaction? Proxy interception normally requires crossing the proxy. The public annotated room handlers call a private helper inside the existing transaction. PostConstruct is too early to rely on proxy interception.

**Exercise.** Extract saveRoom into a service with a command record. Preserve 404 concealment and quota locking. Write negative tests before moving SQL.

## 3. Authentication, CSRF and email ? existing, extended

**Problem.** A stolen or stale session must lose access after a password reset.

**Walkthrough.** ApiController.signedIn replaces the servlet session and issues a fresh CSRF value. DbAccess compares the account session_epoch with the session value. AccountController.reset changes the BCrypt hash and increments the epoch. EmailService records a token digest, purpose, expiry and use state. RequestGuard checks origins. The browser sends X-CSRF-Token with writes. Session cookies simplify revocation on one server. Shared sessions or short-lived tokens would introduce additional infrastructure and revocation decisions.

**Questions**

- Does HttpOnly prevent CSRF? No. It limits JavaScript cookie reads. Browsers may still attach cookies to requests. Origin, SameSite and the CSRF header address request forgery.
- Why BCrypt for passwords but SHA-256 for reset tokens? Human passwords need a slow salted verifier. The token is generated from 32 random bytes. Its digest allows lookup without storing the bearer value in SQL.
- What prevents duplicate redemption? The conditional UPDATE requires used=false and checks exactly one affected row. The enclosing transaction also covers the account change.
- Is profile review identity verification? No. Email proves mailbox access. Profile review checks content. Neither proves legal identity.

**Exercise.** Run tests/dev_mail.py. Add an expired SQL token and assert reset fails without changing the epoch. Explain why the local outbox cannot run against PostgreSQL.

## 4. SQL, DBMS, JDBC and Flyway ? existing, extended

**Problem.** Existing profiles and photos need new fields without losing previous records.

**Walkthrough.** Inspect src/main/resources/db/migration V1 through V8 and db/postgresql V9. V2 copies legacy photos to a composite primary key. V4 uses foreign keys and unique membership. V9 creates a partial expression index for discoverable neighbourhoods. DbAccess binds values, converts snake_case keys and obtains generated ids. JDBC exposes SQL and locking explicitly. JPA could simplify entity mapping but requires care with lazy loading and generated joins.

**Questions**

- What is an N+1 query? Loading a list then issuing one or more database calls per entry. Room discovery uses correlated EXISTS for blocks and plans. Group summaries still have per-group reads and are a future batching opportunity.
- Why may a conventional area index be ignored? The query applies LOWER(area). V9 indexes that expression, restricted to discoverable rows. Test selectivity with EXPLAIN ANALYZE on representative data.
- How does Flyway know what ran? flyway_schema_history stores versions, checksums and execution state. Create a new forward migration instead of editing a deployed version.
- Why pool connections? Reuse removes connection startup overhead. Peak connections are bounded by pool size times simultaneous replicas. External I/O in transactions can exhaust the pool.
- Why use prepared statements? Bound parameters remain data. SQL identifiers cannot be bound like values, so dynamic matching columns come from a fixed allowlist.

**Exercise.** Read tests/plans.sql. Predict the plan before running it on rs_check. Compare a common area with a rare one and record buffers and row estimates. Never benchmark on the real database.

## 5. Multithreading and group formation ? new

**Problem.** Two people accept the final invitation at the same moment.

**Walkthrough.** GroupController.accept starts a transaction and locks the household row with SELECT FOR UPDATE. It checks invitation, connection, blocks, compatibility and occupancy again. The winner commits JOINED. The next request observes a full group and returns 409. A composite primary key prevents duplicate membership. A leader can revoke invitations. Leaving transfers leadership or closes an empty group. Group score averages scorable pairs, and combined budget sums individual ranges.

**Questions**

- Why not synchronized? A Java monitor protects one object in one JVM. A database lock coordinates callers sharing the database across processes.
- What if the lock-holder throws? An unchecked exception normally rolls back the transaction and releases database locks. External side effects need separate compensation.
- How do you reproduce a race? WorkflowTest.lastPlaceAndPrivacy uses two executor tasks and a CyclicBarrier to align requests. Assert the unordered outcome set 200 and 409 plus persisted membership.
- How many pairs in an eight-person group? 8 times 7 divided by 2 equals 28. The capacity cap bounds the quadratic work.
- Alternative? An optimistic version column can detect conflicts and retry. The current small groups favour a short serialized decision.

**Exercise.** Add simultaneous leave and accept calls and assert capacity never exceeds eight. Test leadership transfer, revoked invites and rejoining without previous chat access.

## 6. Messaging, WebSockets and advanced Java ? existing history, new signals

**Problem.** Deliver timely updates without trusting client-provided participant ids.

**Walkthrough.** InboxSocket checks the origin and HTTP session. A ConcurrentHashMap tracks live sockets. Sending uses synchronization per socket. The only frame is refresh. React refetches authorized REST data, merges messages by id and marks incoming messages read when visible. A cursor selects older rows. Groups.jsx polls group history independently.

**Questions**

- Why REST after a socket event? One authorization path handles reads, blocks and revocation. The extra round trip buys simpler confidentiality and recovery.
- Does a concurrent map make WebSocketSession.sendMessage thread-safe? No. It protects map operations. Concurrent sends on one session still need coordination.
- What does Sent mean? The server persisted the message. Read indicates an acknowledgement from a visible client. Neither proves that a person understood it.
- How would horizontal scaling work? Future shared sessions, a distributed event bus and user-to-node routing. Account checks still belong on reads.
- How are calls verified? Chrome processes exchange WebRTC streams using test devices. Relay-only connections on physical devices and separate networks still need testing.

**Exercise.** Disconnect one tab, send three messages and reconnect. Verify ordered unique ids. Test blocked users with a socket already open.

## 7. React, JavaScript and responsive design ? existing, extended

**Problem.** A stale asynchronous response must not replace another conversation or search.

**Walkthrough.** frontend/src/main.jsx uses useState for views, useEffect for fetches and cleanup, useRef for the active conversation, and useMemo for filtered profiles. Preferences.jsx handles multi-select rules. Groups.jsx renders membership actions. vacancies.jsx creates previews and revokes object URLs. React components reuse fields and cards. The current source is JSX. A TypeScript migration could prevent array versus string confusion.

**Questions**

- What bug did browser testing reveal? Stored mandatory preferences arrived as comma-separated text. The update endpoint accepted arrays. The editor now normalizes the representation on submit.
- Why clean up effects? Previous timers or sockets may otherwise update stale state. An effect cleanup cancels scheduled work or ignores late results.
- Why list keys? Stable message ids let React reconcile items after pagination. An array index changes when earlier history is inserted.
- Why use FormData? It lets the browser generate multipart boundaries. Manually setting a JSON content type would break photo parsing.

**Exercise.** Extend tests/vacancy_browser.py to check a mandatory filter at 320 pixels. Replace one effect's stale-response flag with AbortController and test cancellation.

## 8. Vacancies, ownership and photo storage ? existing, extended

**Problem.** A tenant must advertise a vacancy and share photos while retaining control over edits.

**Walkthrough.** ApiController.saveRoom checks the caller, bounds input and locks the account for new listing quotas. RoomPhotoController validates JPEG or PNG, caps dimensions, decodes and re-encodes to a bounded JPEG. Read authorization joins listing, host, viewer and block state. PhotoObjects and MountedPhotos add optional private mirror writes. PostgreSQL remains the authoritative recovery path. A cloud-native SDK is a future option for lifecycle and signed access controls.

**Questions**

- Why not trust the browser's image extension? The name and client MIME value are supplied by the uploader. Decode the content and enforce limits before storing.
- Why both a role and an owner check? A USER role permits creating listings. The owner_id predicate limits changes to that account. TENANT and OWNER are self-declared listing labels.
- What if file creation succeeds and SQL rolls back? TransactionSynchronization removes the new mirror object on rollback. Old keys are retired after commit. A process crash can still orphan objects.
- How would you measure engagement? The open counter counts repeat non-owner opens. It does not count unique people or prove demand.

**Exercise.** Submit two images where the second is invalid. Verify the first mirror is removed, the old gallery remains and review state is unchanged. Add a disk-full test.

## 9. Administration, moderation and SOLID ? existing, extended

**Problem.** A person must not grant themselves approval by modifying a browser request.

**Walkthrough.** AdminController calls DbAccess.admin on the server. It validates state transitions, updates the target and inserts moderation_audit within one transaction. marketplace.jsx presents moderation actions. A duplicate flag compares active listings by city, area, rent and title. Profile approval applies to the reviewed content and resets on profile update.

**Questions**

- Where does single responsibility hold? MatchEngine only compares profiles. The large ApiController still needs extraction. Do not claim perfect SOLID compliance.
- Where is dependency inversion used? RoomPhotoController depends on PhotoObjects. A second storage implementation can implement the same contract. Constructor injection supports mocking.
- Is the duplicate flag a fraud classifier? No. Different units may share a description or price, and different wording can conceal copies. A moderator reviews the evidence.
- Why store an audit reason? It records who changed what and why. A database row alone is not tamper-proof storage.

**Exercise.** Extend WorkflowTest with two moderators reviewing the same revision. Design a version predicate to prevent approval of an edit that a reviewer has not seen.

## 10. Billing and external APIs ? existing, extended

**Problem.** A forged callback or repeated event must not grant benefits.

**Walkthrough.** BillingController.checkout checks the selected plan and provider price and stores a pending subscription. The hosted flow redirects externally. confirm validates a signed payment id against the local subscription record. webhook validates the raw payload and checks the event id under a row lock. BillingService.updateFromProvider reconciles state and paid period. activePlan requires a valid future period. The test configuration rejects live mode.

**Questions**

- Why not grant a subscription after a browser redirect? A browser navigation alone says nothing about payment. A signed receipt also does not establish current subscription entitlement. Reconcile server-side.
- How does idempotency work? A primary key prevents duplicate payment receipt ids. Webhook events use a unique event id. A repeated event for the same locked subscription returns before applying a second transition.
- How does authentication differ from authorization? The callback signature authenticates provider data. The session and user_id predicate authorize access to the local subscription.
- Why is the hosted checkout still a release gate? Provider dashboard configuration, actual delivery and callback routing require test credentials. Local JUnit verification does not demonstrate a remote transaction.

**Exercise.** Use a Mockito provider substitute to return the wrong plan id. Verify that no privileges change. Test expiry and a duplicate valid event, then explain why HTTP retries require idempotency.

## 11. Testing, failure analysis and debugging ? new evidence

**Problem.** A green compilation can hide SQL dialect differences, form serialization errors or deployment races.

**Walkthrough.** MatchEngineTest covers pure comparisons. BillingTest mocks JDBC for state transitions. WorkflowTest combines MockMvc, actual SQL migrations and independent sessions. DemoTest and ProductionSettingsTest check modes. tests/vacancy_browser.py drives three Chrome contexts. tests/dev_mail.py exercises genuine generated links in an isolated local mailbox.

**Questions**

- Why run H2 and PostgreSQL? H2 shortens feedback time. PostgreSQL exercises actual query planning, JDBC behaviour, versioned indexes and locking.
- What did Mockito reveal? The default inline mock maker depended on a Byte Buddy version that did not support local Java 25 class redefinition. The test resource selects subclass mocking for non-final collaborators. The project still targets Java 21.
- How do you debug an empty match page? Inspect profile completion, discoverability, city and budget, mutual requirements, blocks, response data and local UI filters in that order.
- How would you test a race? Arrange two independent tasks and a barrier. Check final stored state and responses rather than sleeping for arbitrary intervals.

**Exercise.** Run both Maven suites, locate failing assertions in target/surefire-reports, and reproduce one intentional fixture failure. Restore the fixture before submitting changes.

## 12. Docker, Kubernetes and operations ? existing Docker, new Kubernetes

**Problem.** Ship the same Java application and frontend with reproducible dependencies and a database that survives restarts.

**Walkthrough.** Dockerfile builds Vite assets and Maven artifacts in separate stages. The final stage runs the executable jar and the optional Python process via deploy/entrypoint.sh as a non-root user. compose.yaml uses a named volume. k8s/local.yaml separates a PostgreSQL Deployment, PVC and Service from the application Deployment. Kustomize generates a Secret using an ignored local file.

**Questions**

- What caused startup restarts? PostgreSQL was still pulling or initializing. A wait-postgres init container now checks readiness before starting Spring. The app startup probe covers slow initialization.
- Why separate probes? Startup delays other probes. Readiness gates traffic based on database health. Liveness checks that the JVM responds without tying restarts to an external database outage.
- Why only one application replica? Sessions, request counters and socket routing are in process. A rolling update can require signing in again. Before scaling distribute those concerns and budget JDBC connections.
- Is a Kubernetes Secret encrypted automatically by base64? No. Restrict access, configure encryption at rest and use an external secret manager for production.
- Why use a ClusterIP? Local port forwarding provides access without publishing an ingress or provisioning a load balancer.

**Exercise.** Follow DEPLOYMENT.md in a disposable cluster. Check rollout status and pod events. Restart the application, verify that the database persists and explain session loss.

## 13. Git, GitHub and CI/CD ? new workflow, remote acceptance workflow

**Problem.** Prevent untested or sensitive changes from reaching a public service.

**Walkthrough.** The feature branch preserves origin/main history. Its first remote scan identified dependencies requiring an upgrade. The proposed team process uses small feature branches, pull requests, review and required checks. .github/workflows/verify.yml builds assets, runs H2 and PostgreSQL tests, Python and browser tests and a local Docker build. It has read-only content permission and no publishing job.

**Questions**

- Does adding .env to .gitignore remove a committed secret? No. Revoke and rotate first. Coordinate any history repair with the repository owner.
- What is the difference between revert and reset? Revert adds a compensating commit. Reset moves a branch pointer and can discard changes. Prefer revert for shared branches.
- How do application and schema rollback differ? A compatible previous image can be restored quickly. A destructive data rollback needs a verified backup, fresh database and reconciliation of later writes.
- What would you add next? Approved dependency scanning, secret scanning, signed image provenance and a gated private staging deployment. Keep production credentials out of untrusted pull requests.

**Exercise.** In a separate practice repository, open a PR with one failing test. Inspect the Actions log, repair it and demonstrate a revert. Do not publish RoomSync for the exercise.

## Interview honesty checklist

Demonstrate the steps in TEST_REPORT.md. Call the score a weighted alignment estimate. Describe the private mounted mirror as optional. Describe Kubernetes as a local demonstration. Separate real token issuance and local signature tests from email delivery or financial settlement. Treat external delivery, cloud provider validation, WebRTC, identity verification, shared sessions and legal review as future work.
