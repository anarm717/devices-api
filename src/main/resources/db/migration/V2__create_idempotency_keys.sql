-- One row per Idempotency-Key used on POST /api/v1/devices.
-- The primary key is what makes two concurrent requests with the same key safe.
CREATE TABLE idempotency_keys (
    idempotency_key VARCHAR(255) PRIMARY KEY,
    request_hash    VARCHAR(64)  NOT NULL,
    device_id       UUID         NOT NULL REFERENCES devices (id) ON DELETE CASCADE,
    created_at      TIMESTAMPTZ  NOT NULL
);

CREATE INDEX idx_idempotency_keys_device ON idempotency_keys (device_id);
