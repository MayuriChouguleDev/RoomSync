CREATE TABLE media_cleanup (
 object_key VARCHAR(48) PRIMARY KEY,
 attempts INTEGER NOT NULL DEFAULT 0,
 retry_at BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX media_cleanup_due ON media_cleanup(retry_at);
