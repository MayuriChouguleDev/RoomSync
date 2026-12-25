# Security review

## Controls and evidence

- BCrypt passwords, cookie-only servlet sessions and fresh session and CSRF values after login. Session epoch rejects stale sessions after reset and suspension. Production requires HTTPS origin, secure cookies, PostgreSQL, email credentials and isolated demo settings.
- RequestGuard applies origin checks, restrictive browser headers and process-local IP limits. Authenticated changes require X-CSRF-Token. Webhooks use raw-body HMAC. Checkout confirmation uses the stored subscription id and an authenticated account, and never directly enables benefits. [Provider signature reference](https://axisbank-docs.razorpay.com/payments/subscriptions/integration-guide).
- Token values are random and only their SHA-256 hashes enter SQL. Verification lifetime is 24 hours. Reset lifetime is 30 minutes. Conditional updates prevent replay. New requests within a minute are suppressed. Development file delivery requires DEV_MAILBOX=true, loopback, development mode and in-memory H2. Protect the local data directory because development letters contain working links.
- User input is bound through JDBC parameters. Dynamic matching column names come from a fixed Java allowlist. Only specified household attributes contribute to matching. No phone, document or precise street address fields are required. Free text and photos can still contain voluntarily entered information.
- WebSocket upgrades require the configured origin and session. Inbox messages contain a generic refresh hint only. REST verifies membership, accepted status, blocks and account status. Socket receivers are checked at dispatch. Group chat requires current membership and excludes pre-join history. Do not use a public proxy that rewrites arbitrary origins to trusted ones.
- Profile review is content moderation. No government ID, identity-document upload, voice recording or biometric processing is implemented. Photos are bounded, decoded and re-encoded before private storage. Administrators can review listing images. Admin accounts cannot bypass direct chat membership.
- Application-level tests cover access denial, stale sessions, read boundaries, concurrent capacity, payment signatures and media rollback. See TEST_REPORT.md for exact scope.

## Outstanding risks

1. The two fetched main commits and staged changes passed Gitleaks. Before publishing, scan all branches and build artifacts, rotate any exposed secrets, review provider credentials and confirm ignored files. Never upload test output, local volumes, kubeconfig or .env files.
2. Protect the database, dev mailbox and mounted volume with restrictive operating-system permissions, encryption, retention and recovery controls. Avoid logging links or query tokens at proxies. Reset timing and registration responses still warrant account enumeration review.
3. Local rate counters and sessions do not coordinate across processes. Scaling requires shared sessions, centralized throttling and socket routing. Add session-expiry cleanup for idle sockets, load tests and anti-spam controls.
4. Review moderation, consent, privacy rights, removal procedures and accessibility before launch. Blocked users may still share a pre-existing group. A block restricts group access and chat for the affected members, who may leave. Membership history and removed-member messages persist.
5. Verify live provider delivery in authorized test environments. No public exposure, paid service, production migration or live charge has been authorized. Keep webhooks behind body-size and request limits.

## Private communications audit

A second WebSocket checks origin, active HTTP session and hello CSRF. Each relay frame requires an accepted unblocked peer. Server timers revoke stale links and clients clear media and location on disconnect. One active private socket per account is supported. Production requires a relay. Rounded property pins can still identify sparse locations. Moderators must reject addresses in listing text and photographs. Forward only sanitized error events. Rate limiting and socket state are process-local.

The first public branch scan identified 10 critical and 9 high Java findings. This prompted migration to the Spring Boot 4 generation, retaining servlet sessions, JDBC and CSRF. Keep the vulnerability gate enabled even for advisories with no patch. See TEST_REPORT.md for the latest result. Deactivation does not erase historical records. Legal retention and destructive erasure tests remain open.

## Dependency retest

The [remediation run](https://github.com/MayuriChouguleDev/RoomSync/actions/runs/51617948587) passed the unchanged high and critical thresholds with zero matching findings for the OS and application jar. The first scan is retained as historical evidence. Continue scanning each release and keep independent security review, erasure and provider checks open.

## Permanent deletion and retention draft for review

Default policy for this test-only release is immediate erasure from the primary database. The server rechecks the current BCrypt password, exact phrase DELETE MY ACCOUNT, session identity, account role, CSRF and origin policy. The endpoint rejects target identifiers. The account row lock serializes checkout. Only cancelled or expired test subscriptions and demo records may be removed. Resolve other statuses with support. Do not enable live billing without a reviewed financial retention policy.

Deletion removes login credentials, tokens, preferences, profile including avatar, favorites, blocks, private messages for both parties, requests, missed calls, visits and meeting addresses, listings, gallery bytes, agreement drafts, associated reports and moderation notes, test subscriptions and receipts. There is no separate saved-room table. Joined survivors keep their own group messages and receive a new leader and generic household name. An empty group is removed. Database failures roll back the deletion. A missing account invalidates all sessions at authorization. The requesting session and active private channel are closed after commit. Location data is transient. Independent messages or screenshots held by others cannot be recalled.

Photo keys are queued transactionally. A worker processes up to 50 every 30 seconds and retries failures after five minutes. Alert on media_cleanup_failed, media_rollback_failed, any queue older than the service objective or repeated failures. Reconcile failed rollback uploads separately. Use a dedicated non-versioned mirror or configure permanent expiry of noncurrent versions. Never reassign a bucket or mount while deletion keys remain. The DB remains authoritative. Provider copies and backup expiry require operational verification.

Proposed limits subject to approval are 30 days for encrypted recovery copies and seven days for sanitized operational logs. These are operator configuration targets. Missed calls expire after 30 days, approved addresses after one hour past the appointment or earlier revocation. Opaque billing delivery IDs remain for replay detection without a local account link. Define and enforce an approved replay window before live billing. Preserve relevant safety evidence only under an approved hold process before admitting real users. An automated legal hold or backup deletion ledger is not implemented. Support must handle prior deactivations and provider erasure separately.
