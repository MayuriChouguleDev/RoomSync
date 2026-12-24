ALTER TABLE profiles ADD COLUMN intentions VARCHAR(120) NOT NULL DEFAULT '';
UPDATE profiles SET intentions=looking;
ALTER TABLE rooms ADD COLUMN listed_by VARCHAR(12) NOT NULL DEFAULT 'UNSPECIFIED' CHECK(listed_by IN ('TENANT','OWNER','UNSPECIFIED'));
ALTER TABLE rooms ADD COLUMN vacancy_state VARCHAR(12) NOT NULL DEFAULT 'OPEN' CHECK(vacancy_state IN ('OPEN','PAUSED','FILLED','DELETED'));
UPDATE rooms SET vacancy_state='PAUSED' WHERE NOT active;
ALTER TABLE rooms ADD COLUMN maintenance INT NOT NULL DEFAULT 0 CHECK(maintenance>=0);
ALTER TABLE rooms ADD COLUMN furnishing VARCHAR(30) NOT NULL DEFAULT 'Unspecified';
ALTER TABLE rooms ADD COLUMN occupants INT CHECK(occupants>=0);
ALTER TABLE rooms ADD COLUMN vacancies INT CHECK(vacancies>0);
ALTER TABLE rooms ADD COLUMN house_rules VARCHAR(1000) NOT NULL DEFAULT '';
ALTER TABLE rooms ADD COLUMN facilities VARCHAR(600) NOT NULL DEFAULT '';
ALTER TABLE rooms ADD COLUMN paid_facilities VARCHAR(600) NOT NULL DEFAULT '';
ALTER TABLE rooms ADD COLUMN sleep VARCHAR(40) NOT NULL DEFAULT '';
ALTER TABLE rooms ADD COLUMN clean VARCHAR(40) NOT NULL DEFAULT '';
ALTER TABLE rooms ADD COLUMN smoke VARCHAR(40) NOT NULL DEFAULT '';
ALTER TABLE rooms ADD COLUMN pet VARCHAR(40) NOT NULL DEFAULT '';
CREATE TABLE room_photos (
 room_id BIGINT NOT NULL REFERENCES rooms(id),
 position_no INT NOT NULL CHECK(position_no BETWEEN 0 AND 7),
 photo BYTEA NOT NULL,
 PRIMARY KEY(room_id,position_no)
);
INSERT INTO room_photos(room_id,position_no,photo) SELECT room_id,0,photo FROM room_images;
CREATE INDEX idx_rooms_owner_state ON rooms(owner_id,vacancy_state);
CREATE INDEX idx_rooms_market ON rooms(active,review_state,rent,id);
CREATE INDEX idx_connections_sender ON connections(sender,id);
