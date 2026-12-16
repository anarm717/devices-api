CREATE TABLE devices (
    id            UUID         PRIMARY KEY,
    name          VARCHAR(100) NOT NULL,
    brand         VARCHAR(100) NOT NULL,
    state         VARCHAR(16)  NOT NULL,
    creation_time TIMESTAMPTZ  NOT NULL,
    version       BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT devices_state_check CHECK (state IN ('AVAILABLE', 'IN_USE', 'INACTIVE'))
);

-- Filters on the collection endpoint. Brand is matched case-insensitively.
CREATE INDEX idx_devices_state ON devices (state);
CREATE INDEX idx_devices_brand_lower ON devices (LOWER(brand));
