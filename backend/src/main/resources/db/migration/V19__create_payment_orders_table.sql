-- =============================================
-- V19: Create payment_orders table for Razorpay
-- order-to-bill correlation & idempotency
-- =============================================

CREATE TABLE payment_orders (
    id                  UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    razorpay_order_id   VARCHAR(200)    NOT NULL UNIQUE,
    bill_id             UUID            NOT NULL REFERENCES bills(id) ON DELETE CASCADE,
    society_id          UUID            NOT NULL REFERENCES societies(id) ON DELETE CASCADE,
    flat_id             UUID            NOT NULL REFERENCES flats(id) ON DELETE CASCADE,
    amount_paise        BIGINT          NOT NULL,
    status              VARCHAR(20)     NOT NULL DEFAULT 'CREATED',
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),

    CONSTRAINT payment_orders_status_check CHECK (status IN ('CREATED', 'PAID', 'FAILED'))
);

CREATE INDEX payment_orders_bill_id_status_idx ON payment_orders (bill_id, status);
CREATE INDEX payment_orders_society_id_idx ON payment_orders (society_id);
