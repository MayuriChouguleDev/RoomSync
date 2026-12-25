# Private release operations

Keep staging behind an identity gateway or VPN on an isolated HTTPS hostname. Allow WSS upgrades with the original Origin. Use synthetic accounts only. The gateway must also cover photos, API and socket paths. Use a separate database, mail sender, secrets and storage namespace. Keep public access disabled.

## Provider setup

1. Use a single Docker service serving both the SPA and API. Set ROOMSYNC_ENV=production, DEMO_ENABLED=false, COOKIE_SECURE=true, REQUIRE_EMAIL_VERIFICATION=true, DEV_MAILBOX=false, ALLOW_LEGACY_BASELINE=false and PUBLIC_URL to the exact HTTPS origin. Set DB_JDBC_URL to the private PostgreSQL JDBC URL with certificate verification, DB_USERNAME and DB_PASSWORD through the secret manager. Enable PostGIS before migrations. Provision ADMIN_EMAIL and ADMIN_PASSWORD for a dedicated reviewer and CONTACT_EMAIL for monitored support. Never expose bootstrap secrets to Vite.
2. Verify the sending domain in Resend, publish its DNS records and set MAIL_FROM and a sending-only RESEND_API_KEY. Test verification, reset, replay and revocation with two approved inboxes. Disable link tracking. Never collect reset URLs in access logs.
3. Mount a private writable persistent directory at /media/rooms and set PHOTO_VOLUME=/media/rooms. Verify two uploads, restart, compare database and volume hashes and confirm anonymous and blocked access is denied. The DB serves the bytes. A mounted mirror is supported. Alternatively configure the S3 mirror below. Automatic orphan reconciliation remains open.
4. Create a MapTiler browser key restricted to the staging origin, set MAPTILER_PUBLIC_KEY, enable raster streets-v2 tiles, check attribution, quota alerts and denied GPS. The key is client-visible. Keep exact addresses out of listing text and images.
5. Use an approved coturn host with a valid certificate, use-auth-secret, a private static-auth-secret matching TURN_SECRET, a realm, private destination restrictions, bandwidth limits and a bounded UDP relay range. Set STUN_URL=stun:relay.example.org:3478 and TURN_URL=turn:relay.example.org:3478?transport=udp,turns:relay.example.org:5349?transport=tcp using the actual host. Permit these ports and the configured relay range. Verify relay candidate pairs, media both ways, camera switch, network loss, rejection and expiry across cellular and Wi-Fi. Production calls require relay transport.
6. Default BILLING_MODE=disabled. For a dedicated sandbox only set test, RAZORPAY_KEY_ID (test prefix), RAZORPAY_KEY_SECRET, RAZORPAY_WEBHOOK_SECRET and separate RAZORPAY_PLUS_PLAN_ID and RAZORPAY_PRO_PLAN_ID from test plans. Configure subscription lifecycle events to HTTPS /api/billing/webhook through an approved restricted ingress. Test hosted checkout, invalid signatures, duplicate deliveries, cancellation and reconciliation. Keep live keys absent.
7. Forward sanitized http_failure lines and request IDs to restricted monitoring. Alert on sustained 5xx, failed health probes, disk pressure, missing backups and mail errors. Test notification delivery. Strip cookies, query strings, search headers, SDP and payloads. External alert delivery remains unverified.

## Cost assumptions in USD per month

Planning estimates exclude taxes, labour, exceptional egress and payment fees. Check vendor pricing before purchase.

| Environment | Expected spend | Assumptions |
|---|---:|---|
| Development | 0 | Existing workstation, H2 or local PostGIS, local mailbox and synthetic devices |
| Private staging | 50–85 | Small app, managed database, commercial tiles and a low-volume relay |
| Initial production | 90–180 | Larger single app and database, backups, relay traffic, domain, mail and monitoring. High availability costs extra. |

[Render](https://render.com/pricing) lists entry paid compute and database tiers. Budget $7–25 for web and $6–19 for a small database plus storage. Avoid idle suspension for calls and ephemeral disks for media. [MapTiler](https://www.maptiler.com/cloud/pricing/) Flex starts around $30. Do not assume free commercial tile use. [Resend](https://resend.com/pricing) free mail caps at 100/day and 3,000/month, with $20 budgeted for Pro. Allow $6–30 for coturn and traffic, $1–3 for domain amortization with managed TLS and $5–30 for backups, private access and monitoring. [R2](https://developers.cloudflare.com/r2/pricing/) standard storage costs $0.015/GB-month before allowances and operations if a future adapter is approved. Measure relay GB, tile requests, image growth and DB saturation before scaling. Kubernetes is unnecessary for the initial single process.

## Support, moderation and retention

Operators must staff CONTACT_EMAIL before admitting users. Triage urgent danger and fraud first. Advise users to contact local emergency services for immediate danger. Record report ID, time and minimal evidence. Restrict evidence to moderators, review listing authority, suspend or hide abusive content, document the reason and route appeals to another reviewer. Never ask for passwords, payment codes or precise GPS history.

Verify deletion requests through account ownership, revoke access, identify database, mirror, provider and backup records, document any approved hold and confirm removal after expiry. Deactivation alone retains records. Permanent deletion now removes active records as described in SECURITY.md. A legally approved retention schedule, operator identity, refund rules and legal sign-off on frontend/public/legal.html remain release gates.

## Release candidate 2.0.0-rc.1 · private configuration checklist

Use an environment-specific secret manager. Do not place real values in files, Slack, chat, CI artifacts or the repository. Separate operator, reviewer and provider permissions. Configure only dedicated test resources. The existing root render.yaml is for demo use. Use deploy/staging.yaml for a separate private service.

| Service | Configuration and verification | Incremental monthly estimate |
|---|---|---|
| [Render private compute](https://render.com/docs/private-services) | Private Docker service on 0.5c-512mb. Set PUBLIC_URL to the protected gateway origin, CONTACT_EMAIL to the support inbox. ML_TOKEN is generated. Use ADMIN_EMAIL and ADMIN_PASSWORD once for a dedicated reviewer if needed. Confirm the gateway denies uninvited browsers and forwards WSS. | $7 plus gateway |
| [Render Postgres](https://render.com/pricing) | Basic 256 MB. DB_HOST, DB_PORT, DB_NAME, DB_USERNAME, DB_PASSWORD come from the private database. DB_SSLMODE=require encrypts internal connections. Use verify-full with a trusted CA where supported. Check the extension and index per DATABASE.md. | $6 plus disk and backup allowance |
| [AWS S3](https://aws.amazon.com/s3/pricing/) | Optional private mirror. Create an isolated encrypted bucket with [Block Public Access](https://docs.aws.amazon.com/AmazonS3/latest/userguide/access-control-block-public-access.html) enabled. Leave PHOTO_VOLUME empty. Set PHOTO_S3_BUCKET, PHOTO_S3_REGION, AWS_ACCESS_KEY_ID and AWS_SECRET_ACCESS_KEY. For temporary credentials include AWS_SESSION_TOKEN and rotate before expiry with a restart. Grant only GetObject, PutObject and DeleteObject on the rooms/* prefix. Upload, verify private readback, restart, delete and verify object absence. | Allow $1–5 initially for storage, requests and transfer |
| [Resend](https://resend.com/pricing) | RESEND_API_KEY and MAIL_FROM from a separate verified domain. Check delivery headers, expiry and reset with staging inboxes. | $0 within limits or $20 |
| Razorpay | Use only the test keys, plan IDs and signed webhook above. Validate invalid, duplicate and delayed events. Disable the integration again after testing. | $0 test transactions |
| [MapTiler](https://docs.maptiler.com/cloud/api/geocoding/) | The origin-restricted MAPTILER_PUBLIC_KEY must permit raster tiles and forward geocoding. Search a locality, choose a centre and verify nearby prices and failure fallback. No private visit addresses are sent to geocoding. | Budget $30 plus usage |
| coturn | STUN_URL, TURN_URL and a high-entropy TURN_SECRET must match the relay configuration above. Check UDP and TLS independently. | $6–30 including estimated bandwidth |
| [Monitoring](https://render.com/docs/log-streams) | No application key required for native logs. Configure a TLS log destination and its token only at the provider. Limit export to sanitized events. Probe /api/health from inside the network every minute. Trigger and acknowledge a test alert. | Allow $0–15 plus access gateway costs |

The $13 compute and database base excludes storage and network charges. [Free Render web services](https://render.com/docs/free) sleep after 15 idle minutes and free Postgres expires after 30 days. Neither provides an always-on private calling environment. Development can stay local at $0. Keep the preliminary staging and production envelopes above, subject to region, private gateway, log retention and traffic quotes. Approve the actual bill before provisioning.

### Final gates

- [ ] Assign support and incident owners, publish operator details and obtain legal approval for the [privacy and service terms draft](frontend/public/legal.html), retention schedule and complaint process.
- [ ] Validate the protected staging endpoint, provider checklist, database recovery and a previous passing revision rollback.
- [ ] Complete the device matrix in TEST_REPORT.md, including screen readers, network handover and real relay traffic.
- [ ] Review the complete branch diff and scan results, approve the merge separately and sign the release tag. Keep automatic public deployment and live billing disabled.

### Incident and support procedure

Acknowledge account compromise, unwanted tracking or data exposure urgently. Assign an incident lead, capture redacted request IDs and times, restrict the affected route at the gateway and end affected sessions. Shut down signalling if revoke or block controls fail. Rotate compromised credentials, preserve minimal access-controlled evidence and engage the privacy lead to evaluate notice obligations. Restore a known good version, retest the affected permissions with two accounts and monitor before reopening. Record impact, corrective actions and owners. For fraud, quarantine listings, review connected reports, contact affected users through verified channels and allow appeal. Never make account recovery contingent on sending a payment or sharing a code.
