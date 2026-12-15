-- Promo codes: a percentage off the sticker price of a new order (single
-- sticker and pack of 2), created by an admin for a date window.

CREATE TABLE promo_codes (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    -- Upper case A-Z, 0-9 and '-', stored as the customer types it (normalised).
    code        VARCHAR(32)  NOT NULL,
    percent_off INTEGER      NOT NULL,
    -- Valid from valid_from (inclusive) to valid_until (exclusive), UTC.
    valid_from  TIMESTAMP    NOT NULL,
    valid_until TIMESTAMP    NOT NULL,
    -- NULL = unlimited.
    max_uses    INTEGER,
    used_count  INTEGER      NOT NULL DEFAULT 0,
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_by  UUID REFERENCES users (id) ON DELETE SET NULL,
    created_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_promo_codes_code UNIQUE (code),
    CONSTRAINT chk_promo_percent CHECK (percent_off BETWEEN 1 AND 90),
    CONSTRAINT chk_promo_window CHECK (valid_until > valid_from),
    CONSTRAINT chk_promo_max_uses CHECK (max_uses IS NULL OR max_uses > 0),
    CONSTRAINT chk_promo_used CHECK (used_count >= 0)
);

-- The code a new order used and what it took off; the total already includes it.
ALTER TABLE orders
    ADD COLUMN promo_code_id   UUID REFERENCES promo_codes (id) ON DELETE SET NULL,
    ADD COLUMN promo_code      VARCHAR(32),
    ADD COLUMN discount_amount NUMERIC(10, 2) NOT NULL DEFAULT 0,
    ADD CONSTRAINT chk_orders_discount CHECK (discount_amount >= 0);

CREATE INDEX idx_orders_promo_code ON orders (promo_code_id);
