ALTER TABLE messages ADD COLUMN read_at TIMESTAMP;
CREATE INDEX idx_unread ON messages(connection_id,sender,read_at);
ALTER TABLE profiles ADD COLUMN discoverable BOOLEAN NOT NULL DEFAULT TRUE;
