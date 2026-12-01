-- Yearly plans: each sticker is paid for one year from its first activation.
-- Renewals are cash-on-delivery orders that extend existing stickers.

ALTER TABLE stickers
    -- End of the paid year; NULL until the sticker is first activated.
    ADD COLUMN expires_at     TIMESTAMP,
    -- Last reminder e-mail sent for this expires_at (0 = none, see RenewalNotice).
    ADD COLUMN renewal_notice INTEGER NOT NULL DEFAULT 0;

-- Stickers activated before plans existed get their year from activation, and
-- at least 60 more days, so nobody is cut off without notice.
UPDATE stickers
   SET expires_at = GREATEST(bound_at + INTERVAL '1 year',
                             (now() AT TIME ZONE 'UTC') + INTERVAL '60 days')
 WHERE bound_at IS NOT NULL OR status = 'BOUND';

CREATE INDEX idx_stickers_expiry ON stickers (expires_at) WHERE status = 'BOUND';

ALTER TABLE orders
    ADD COLUMN kind       VARCHAR(10) NOT NULL DEFAULT 'NEW',
    -- The signed-in account that placed the order (renewals only).
    ADD COLUMN account_id UUID REFERENCES users (id) ON DELETE SET NULL,
    ADD CONSTRAINT chk_orders_kind CHECK (kind IN ('NEW', 'RENEWAL'));

CREATE INDEX idx_orders_account ON orders (account_id);

-- One row per sticker in a renewal order. The dates are filled when the order
-- is delivered (paid), so a renewal counts once and can be undone exactly.
CREATE TABLE sticker_renewals (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id            UUID NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    sticker_id          UUID NOT NULL REFERENCES stickers (id) ON DELETE CASCADE,
    previous_expires_at TIMESTAMP,
    new_expires_at      TIMESTAMP,
    created_at          TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_sticker_renewals UNIQUE (order_id, sticker_id)
);

CREATE INDEX idx_sticker_renewals_sticker ON sticker_renewals (sticker_id);
