CREATE TABLE payment_receipts(
 payment_id VARCHAR(100) PRIMARY KEY,
 subscription_id BIGINT NOT NULL REFERENCES subscriptions(id),
 verified_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL
);
CREATE INDEX receipts_by_subscription ON payment_receipts(subscription_id,verified_at);
