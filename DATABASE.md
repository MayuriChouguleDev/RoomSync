# Database and local operation

Use Java 21, Maven, Node 22 and Python 3. From frontend run `npm ci` and `npm run build`. From the root run `mvn package` and `python run_local.py`. The launcher uses the packaged jar. Rebuild after edits. For an isolated demo set ROOMSYNC_ENV=demo in a fresh shell before launching. It uses volatile H2. Leave mail and admin settings unset. For local development with a fresh H2 database set DB_JDBC_URL to jdbc:h2:file:./data/new-dev;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE. The original H2 file is never a test fixture.

For production use ROOMSYNC_ENV=production, DEMO_ENABLED=false, COOKIE_SECURE=true, REQUIRE_EMAIL_VERIFICATION=true, PUBLIC_URL set to the HTTPS origin, RESEND_API_KEY, MAIL_FROM, DB_JDBC_URL with verified PostgreSQL TLS, DB_USERNAME and DB_PASSWORD from a secret store. Configure ADMIN_EMAIL and ADMIN_PASSWORD for initial provisioning on a fresh database. Keep billing disabled. Only trust forwarded headers behind a proxy that replaces them. Render blueprint is demo only.

## Migration and recovery

Flyway applies versioned scripts in src/main/resources/db/migration. Never edit applied versions. Legacy schema.sql is for reference only. Automatic baselining and clean are off. No schema changes on real data without approval.

1. Stop writes. Use a restricted PostgreSQL service account and pgpass file. Set PGHOST, PGPORT, PGUSER and PGDATABASE explicitly. Confirm server and database with psql before each operation. Back up roles separately. Use a new timestamped file on encrypted storage.
2. Run `pg_dump -Fc --file=backup.dump` and `pg_restore --list backup.dump`. Check exit codes. Keep an encrypted offsite copy and verify its checksum.
3. On a separate restricted server create an empty database with `createdb roomsync_rehearsal`. Run `pg_restore --exit-on-error --single-transaction --no-owner --no-privileges -d roomsync_rehearsal backup.dump`. Compare row counts, grants, sequences and sample profile, message and photo reads. Disable mail and billing on the rehearsal copy.
4. For a pre-Flyway schema compare the copy against V1 first. On that copy only set ALLOW_LEGACY_BASELINE=true for one startup to baseline at 0 and apply additive scripts. Remove it immediately. Inspect flyway_schema_history and run acceptance tests with synthetic data. Repeat on the intended database only after approval and another backup.
5. For rollback stop writes, preserve the failed database, restore into another fresh database, verify counts and grants, point the previous release at the restored copy and reconcile any later writes before reopening. Never overwrite the original. Schedule daily snapshots and periodic restore drills before launch.

## Advanced schema

| Version | Change |
|---|---|
| V1, V2 | Legacy tables, intentions, ordered galleries and vacancy state |
| V3 | Optional matching columns, confirmed answers, strict preferences and priority |
| V4 | Households, composite membership key, invitations and indexed chat |
| V5 | Read timestamps, unread index and discovery visibility |
| V6 | Profile content review, aggregate opens and duplicate lookup |
| V7 | Unique provider payment ids referencing local subscriptions |
| V8 | Token issue time and unique private mirror keys |
| V9 | PostgreSQL-only partial index on lower(area) and min_budget for discoverable profiles |

The vendor location expands to db/postgresql on PostgreSQL. Eight shared migrations run on H2. V9 has no H2 analogue. Flyway validates checksums on restart. In this build the managed Flyway version reports PostgreSQL 17 and H2 2.2.224 as its tested ceilings. PostgreSQL 18.4 and H2 2.3.232 worked locally with warnings. Use the Compose PostgreSQL 16 path or evaluate a coordinated dependency upgrade before adopting a newer production server. Do not suppress version checks.

Run tests/plans.sql only with psql in rs_check as rs_test. The script inserts negative synthetic ids and rolls back. EXPLAIN ANALYZE executes queries. Read TEST_REPORT.md for measurements. The Hikari default is eight connections per instance with one minimum idle and ten seconds to acquire a connection. Size the total across rolling replicas below the database limit and reserve connections for administration. Provider calls inside billing transactions are still a pool pressure risk.

## Photo storage

Database JPEG bytes remain authoritative. To opt into mirroring set PHOTO_VOLUME to an existing, private, writable directory on a mounted object volume supporting exclusive creation, read-after-write and deletion. Keep it outside static assets. MountedPhotos uses random keys and verifies full readback before commit. It discards new keys after rollback and retires old keys only after successful gallery replacement or clearing. A soft-deleted listing is hidden but retained. Never expose a public bucket.

For existing photos, first rehearse on a restored snapshot. Record row, position, byte count and checksum in a private manifest. Stream copies in batches to new immutable keys, compare readbacks, then bind keys conditionally to the unchanged source rows. Audit missing and orphaned keys after crashes. Retain originals and restore-tested backups until explicit approval for any purge. No automatic historical backfill, physical retention worker or cloud SDK is enabled.

## Visits and spatial deployment

V10 adds visits, missed_calls and rounded pins. Enable PostGIS before PostgreSQL V11. Verify with SELECT indexdef FROM pg_indexes WHERE indexname='rooms_nearby'. If V11 ran without PostGIS, apply its index statement once under DBA change control after enabling the extension and restart. Preserve Flyway checksums. H2 uses distance math. Live GPS and call media have no database columns.

## V12 and deletion

media_cleanup is a transactional outbox for deleted mirrors. It contains only a random file key, attempt count and retry timestamp. Back up the outbox with the database. Preserve the private bucket and volume mapping until all outstanding objects have been reconciled. Never use object keys for public access.
