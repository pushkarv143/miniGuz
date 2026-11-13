-- =====================================================================
-- Phase 16: bookings (the original PropertiesBookDetails / BookHistory).
--
--   HELD (unit reserved, time-boxed) --token paid--> BOOKED --fully paid--> PAID
--     |                                   |                                  |
--   EXPIRED / CANCELLED <------------- CANCELLED          registry recorded -> REGISTERED
--
-- Amounts are NUMERIC(19,2) rupees (the old code kept them in strings).
-- =====================================================================

CREATE SEQUENCE booking_no_seq START WITH 1;

CREATE TABLE bookings (
    id                     BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid                   UUID          NOT NULL DEFAULT gen_random_uuid(),
    booking_no             VARCHAR(20)   NOT NULL,                     -- BKG-26-000001
    listing_id             BIGINT        NOT NULL REFERENCES listings (id),
    unit_id                BIGINT        NOT NULL REFERENCES listing_units (id),
    plot_id                BIGINT        NOT NULL REFERENCES plots (id),
    buyer_user_id          BIGINT        NOT NULL REFERENCES users (id),
    seller_user_id         BIGINT        NOT NULL REFERENCES users (id),
    agent_user_id          BIGINT        REFERENCES users (id),       -- earns the commission (phase 17)
    team_id                BIGINT        REFERENCES teams (id),
    branch_id              BIGINT        REFERENCES branches (id),
    status                 VARCHAR(12)   NOT NULL CHECK (status IN ('HELD', 'BOOKED', 'PAID', 'REGISTERED', 'CANCELLED',
                                                                    'EXPIRED')),
    unit_price             NUMERIC(19, 2) NOT NULL CHECK (unit_price > 0),
    token_amount           NUMERIC(19, 2) NOT NULL CHECK (token_amount > 0),
    amount_paid            NUMERIC(19, 2) NOT NULL DEFAULT 0 CHECK (amount_paid >= 0),
    currency               VARCHAR(3)    NOT NULL DEFAULT 'INR',
    hold_expires_at        TIMESTAMPTZ,
    booked_at              TIMESTAMPTZ,
    paid_at                TIMESTAMPTZ,
    registered_at          TIMESTAMPTZ,
    registry_number        VARCHAR(50),
    registry_date          DATE,
    cancelled_at           TIMESTAMPTZ,
    cancel_reason          VARCHAR(500),
    version                BIGINT        NOT NULL DEFAULT 0,
    created_at             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uk_bookings_uuid UNIQUE (uuid),
    CONSTRAINT uk_bookings_no UNIQUE (booking_no),
    CONSTRAINT ck_bookings_paid CHECK (amount_paid <= unit_price)
);
-- One live booking per unit, whatever happens in the application.
CREATE UNIQUE INDEX uk_bookings_live_unit ON bookings (unit_id) WHERE status IN ('HELD', 'BOOKED', 'PAID', 'REGISTERED');
CREATE INDEX idx_bookings_buyer   ON bookings (buyer_user_id, created_at DESC);
CREATE INDEX idx_bookings_seller  ON bookings (seller_user_id);
CREATE INDEX idx_bookings_agent   ON bookings (agent_user_id);
CREATE INDEX idx_bookings_team    ON bookings (team_id);
CREATE INDEX idx_bookings_branch  ON bookings (branch_id);
CREATE INDEX idx_bookings_expiry  ON bookings (hold_expires_at) WHERE status = 'HELD';

-- Append-only history of everything that happened to a booking.
CREATE TABLE booking_events (
    id             BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    booking_id     BIGINT       NOT NULL REFERENCES bookings (id) ON DELETE CASCADE,
    type           VARCHAR(30)  NOT NULL,
    from_status    VARCHAR(12),
    to_status      VARCHAR(12),
    amount         NUMERIC(19, 2),
    actor_user_id  BIGINT       REFERENCES users (id),
    note           VARCHAR(500),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_booking_events_booking ON booking_events (booking_id, id);
