-- =====================================================================
-- Phase 18: property care, portfolio, rewards.
-- From the original PropertyCareService, PropertyPortfolio (isReSale) and
-- SystemBonousHelper (bonus category, activate / expire dates).
-- =====================================================================

-- ---------------------------------------------------------------------
-- Property care: inspections of a customer's land while they are away.
-- ---------------------------------------------------------------------
CREATE TABLE care_contracts (
    id                        BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid                      UUID          NOT NULL DEFAULT gen_random_uuid(),
    plot_id                   BIGINT        NOT NULL REFERENCES plots (id),
    customer_user_id          BIGINT        NOT NULL REFERENCES users (id),
    plan                      VARCHAR(12)   NOT NULL CHECK (plan IN ('BASIC', 'STANDARD', 'PREMIUM')),
    status                    VARCHAR(10)   NOT NULL CHECK (status IN ('PENDING', 'ACTIVE', 'EXPIRED', 'CANCELLED')),
    annual_price              NUMERIC(19, 2) NOT NULL CHECK (annual_price > 0),
    inspection_interval_days  INTEGER       NOT NULL CHECK (inspection_interval_days > 0),
    start_date                DATE,
    end_date                  DATE,
    next_inspection_due       DATE,
    inspector_user_id         BIGINT        REFERENCES users (id),
    team_id                   BIGINT        REFERENCES teams (id),
    branch_id                 BIGINT        REFERENCES branches (id),
    cancel_reason             VARCHAR(500),
    created_at                TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at                TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uk_care_contracts_uuid UNIQUE (uuid),
    CONSTRAINT ck_care_contracts_dates CHECK (end_date IS NULL OR start_date IS NULL OR end_date > start_date)
);
CREATE UNIQUE INDEX uk_care_contracts_live_plot ON care_contracts (plot_id, customer_user_id)
    WHERE status IN ('PENDING', 'ACTIVE');
CREATE INDEX idx_care_contracts_customer  ON care_contracts (customer_user_id);
CREATE INDEX idx_care_contracts_inspector ON care_contracts (inspector_user_id, next_inspection_due);
CREATE INDEX idx_care_contracts_status    ON care_contracts (status, end_date);

CREATE TABLE care_inspections (
    id                   BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    contract_id          BIGINT        NOT NULL REFERENCES care_contracts (id) ON DELETE CASCADE,
    inspector_user_id    BIGINT        NOT NULL REFERENCES users (id),
    inspected_on         DATE          NOT NULL,
    boundary_intact      BOOLEAN       NOT NULL,
    encroachment_found   BOOLEAN       NOT NULL,
    remarks              VARCHAR(2000) NOT NULL,
    photo_file_id        UUID          REFERENCES stored_files (id),
    latitude             NUMERIC(9, 6),
    longitude            NUMERIC(9, 6),
    created_at           TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_care_inspections_contract ON care_inspections (contract_id, inspected_on DESC);

-- ---------------------------------------------------------------------
-- Portfolio: valuations of plots over time, and resale requests.
-- ---------------------------------------------------------------------
CREATE TABLE plot_valuations (
    id           BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    plot_id      BIGINT        NOT NULL REFERENCES plots (id),
    value        NUMERIC(19, 2) NOT NULL CHECK (value > 0),        -- whole plot
    valued_on    DATE          NOT NULL,
    source       VARCHAR(20)   NOT NULL CHECK (source IN ('MANUAL', 'GOVERNMENT_RATE', 'MARKET_SURVEY')),
    note         VARCHAR(500),
    valued_by    BIGINT        REFERENCES users (id),
    created_at   TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_plot_valuations_plot ON plot_valuations (plot_id, valued_on DESC, id DESC);

CREATE TABLE resale_requests (
    id               BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    booking_id       BIGINT        NOT NULL REFERENCES bookings (id),
    customer_user_id BIGINT        NOT NULL REFERENCES users (id),
    asking_price     NUMERIC(19, 2) NOT NULL CHECK (asking_price > 0),
    note             VARCHAR(1000),
    status           VARCHAR(12)   NOT NULL CHECK (status IN ('OPEN', 'IN_PROGRESS', 'CLOSED')),
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uk_resale_requests_open ON resale_requests (booking_id) WHERE status IN ('OPEN', 'IN_PROGRESS');

-- ---------------------------------------------------------------------
-- Rewards: referral rewards and bonus campaigns, as credits (Rs) a customer can use.
-- ---------------------------------------------------------------------
CREATE TABLE bonus_campaigns (
    id          BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name        VARCHAR(100)  NOT NULL,
    category    VARCHAR(30)   NOT NULL,                             -- FESTIVE, LOYALTY, FIRST_PLOT...
    amount      NUMERIC(19, 2) NOT NULL CHECK (amount > 0),
    starts_on   DATE          NOT NULL,
    ends_on     DATE          NOT NULL,
    valid_days  INTEGER       NOT NULL DEFAULT 365 CHECK (valid_days > 0),
    active      BOOLEAN       NOT NULL DEFAULT TRUE,
    created_by  BIGINT        REFERENCES users (id),
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_bonus_campaigns_dates CHECK (ends_on >= starts_on)
);

CREATE TABLE rewards (
    id            BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id       BIGINT        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    type          VARCHAR(10)   NOT NULL CHECK (type IN ('REFERRAL', 'BONUS')),
    amount        NUMERIC(19, 2) NOT NULL CHECK (amount > 0),
    status        VARCHAR(10)   NOT NULL CHECK (status IN ('AVAILABLE', 'REDEEMED', 'EXPIRED')),
    source_ref    VARCHAR(64)   NOT NULL,                           -- referral id / campaign id
    campaign_id   BIGINT        REFERENCES bonus_campaigns (id),
    expires_on    DATE          NOT NULL,
    redeemed_at   TIMESTAMPTZ,
    redeemed_ref  VARCHAR(100),
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uk_rewards_source UNIQUE (user_id, type, source_ref)
);
CREATE INDEX idx_rewards_user ON rewards (user_id, status);
