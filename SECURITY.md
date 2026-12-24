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
