ALTER TABLE accounts ADD COLUMN profile_review VARCHAR(12) DEFAULT 'NONE' NOT NULL
 CHECK(profile_review IN ('NONE','PENDING','APPROVED','REJECTED'));
ALTER TABLE rooms ADD COLUMN detail_opens BIGINT DEFAULT 0 NOT NULL;
CREATE INDEX idx_duplicate_rooms ON rooms(city,area,rent);
