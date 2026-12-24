# Private release operations

Keep staging behind an identity gateway or VPN on an isolated HTTPS hostname. Allow WSS upgrades with the original Origin. Use synthetic accounts only. The gateway must also cover photos, API and socket paths. Use a separate database, mail sender, secrets and storage namespace. Keep public access disabled.

## Provider setup

1. Use a single Docker service serving both the SPA and API. Set ROOMSYNC_ENV=production, DEMO_ENABLED=false, COOKIE_SECURE=true, REQUIRE_EMAIL_VERIFICATION=true, DEV_MAILBOX=false, ALLOW_LEGACY_BASELINE=false and PUBLIC_URL to the exact HTTPS origin. Set DB_JDBC_URL to the private PostgreSQL JDBC URL with certificate verification, DB_USERNAME and DB_PASSWORD through the secret manager. Enable PostGIS before migrations. Provision ADMIN_EMAIL and ADMIN_PASSWORD for a dedicated reviewer and CONTACT_EMAIL for monitored support. Never expose bootstrap secrets to Vite.
2. Verify the sending domain in Resend, publish its DNS records and set MAIL_FROM and a sending-only RESEND_API_KEY. Test verification, reset, replay and revocation with two approved inboxes. Disable link tracking. Never collect reset URLs in access logs.
3. Mount a private writable persistent directory at /media/rooms and set PHOTO_VOLUME=/media/rooms. Verify two uploads, restart, compare database and volume hashes and confirm anonymous and blocked access is denied. The DB serves the bytes. A mounted mirror is supported. Native S3 retrieval and automatic reconciliation remain open.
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

Verify deletion requests through account ownership, revoke access, identify database, mirror, provider and backup records, document any approved hold and confirm removal after expiry. Deactivation alone retains records. A tested erasure workflow, retention schedule, operator identity, refund rules and legal sign-off on frontend/public/legal.html remain release gates.
