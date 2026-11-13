-- =====================================================================
-- Phase 17: payments, double-entry ledger, refunds, agent commissions.
--
-- Money is NUMERIC(19,2) rupees. Balances are never stored: they are sums of
-- ledger entries, and every journal balances (debits = credits).
-- =====================================================================

CREATE SEQUENCE payment_no_seq START WITH 1;

CREATE TABLE payments (
    id                   BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid                 UUID          NOT NULL DEFAULT gen_random_uuid(),
    payment_no           VARCHAR(20)   NOT NULL,                         -- PAY-26-000001
    booking_id           BIGINT        NOT NULL REFERENCES bookings (id),
    payer_user_id        BIGINT        NOT NULL REFERENCES users (id),
    agent_user_id        BIGINT        REFERENCES users (id),
    team_id              BIGINT        REFERENCES teams (id),
    branch_id            BIGINT        REFERENCES branches (id),
    amount               NUMERIC(19, 2) NOT NULL CHECK (amount > 0),
    currency             VARCHAR(3)    NOT NULL DEFAULT 'INR',
    provider             VARCHAR(20)   NOT NULL,
    provider_order_id    VARCHAR(100)  NOT NULL,
    provider_payment_id  VARCHAR(100),
    -- CREATED -> SUCCEEDED (applied to the booking) | FAILED
    -- SUCCEEDED but the booking could not take it (hold expired...) -> UNAPPLIED -> refunded
    status               VARCHAR(12)   NOT NULL CHECK (status IN ('CREATED', 'SUCCEEDED', 'FAILED', 'UNAPPLIED',
                                                                  'REFUNDED')),
    failure_reason       VARCHAR(500),
    captured_at          TIMESTAMPTZ,
    version              BIGINT        NOT NULL DEFAULT 0,
    created_at           TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uk_payments_uuid UNIQUE (uuid),
    CONSTRAINT uk_payments_no UNIQUE (payment_no),
    CONSTRAINT uk_payments_order UNIQUE (provider, provider_order_id)
);
CREATE INDEX idx_payments_booking ON payments (booking_id, created_at);
CREATE INDEX idx_payments_payer   ON payments (payer_user_id, created_at DESC);

-- Webhook de-duplication: providers retry deliveries; each event is processed once.
CREATE TABLE payment_webhook_events (
    provider     VARCHAR(20)   NOT NULL,
    event_id     VARCHAR(100)  NOT NULL,
    received_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    PRIMARY KEY (provider, event_id)
);

-- Refunds need a second person (maker-checker), except automatic ones for late payments.
CREATE TABLE refunds (
    id                  BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    payment_id          BIGINT        NOT NULL REFERENCES payments (id),
    booking_id          BIGINT        NOT NULL REFERENCES bookings (id),
    amount              NUMERIC(19, 2) NOT NULL CHECK (amount > 0),
    status              VARCHAR(10)   NOT NULL CHECK (status IN ('REQUESTED', 'PROCESSED', 'REJECTED')),
    reason              VARCHAR(500)  NOT NULL,
    requested_by        BIGINT        REFERENCES users (id),            -- null = the system
    decided_by          BIGINT        REFERENCES users (id),
    decided_at          TIMESTAMPTZ,
    provider_refund_id  VARCHAR(100),
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_refunds_status ON refunds (status, created_at);
CREATE UNIQUE INDEX uk_refunds_open_payment ON refunds (payment_id) WHERE status IN ('REQUESTED', 'PROCESSED');

-- ---------------------------------------------------------------------
-- Double-entry ledger
-- ---------------------------------------------------------------------
CREATE TABLE ledger_accounts (
    code   VARCHAR(40)  PRIMARY KEY,
    name   VARCHAR(100) NOT NULL,
    type   VARCHAR(10)  NOT NULL CHECK (type IN ('ASSET', 'LIABILITY', 'REVENUE', 'EXPENSE'))
);
INSERT INTO ledger_accounts (code, name, type) VALUES
    ('GATEWAY_CLEARING',   'Money held at the payment gateway', 'ASSET'),
    ('BANK',               'Company bank account',              'ASSET'),
    ('BUYER_ADVANCES',     'Money received from buyers before the sale completes', 'LIABILITY'),
    ('SELLER_PAYABLE',     'Sale proceeds owed to sellers',     'LIABILITY'),
    ('COMMISSION_PAYABLE', 'Commissions owed to agents',        'LIABILITY'),
    ('PLATFORM_REVENUE',   'Platform fees',                     'REVENUE'),
    ('COMMISSION_EXPENSE', 'Agent commissions',                 'EXPENSE');

CREATE TABLE ledger_entries (
    id             BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    journal_id     UUID          NOT NULL,                               -- entries of one transaction
    account_code   VARCHAR(40)   NOT NULL REFERENCES ledger_accounts (code),
    debit          NUMERIC(19, 2) NOT NULL DEFAULT 0 CHECK (debit >= 0),
    credit         NUMERIC(19, 2) NOT NULL DEFAULT 0 CHECK (credit >= 0),
    booking_id     BIGINT        REFERENCES bookings (id),
    payment_id     BIGINT        REFERENCES payments (id),
    commission_id  BIGINT,
    memo           VARCHAR(200)  NOT NULL,
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_ledger_one_side CHECK ((debit = 0) <> (credit = 0))
);
CREATE INDEX idx_ledger_entries_journal ON ledger_entries (journal_id);
CREATE INDEX idx_ledger_entries_account ON ledger_entries (account_code, created_at);
CREATE INDEX idx_ledger_entries_booking ON ledger_entries (booking_id);

-- ---------------------------------------------------------------------
-- Agent commissions (the original agentCommission / isAgentCommissionAllow)
-- ---------------------------------------------------------------------
CREATE TABLE commissions (
    id                 BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    booking_id         BIGINT        NOT NULL REFERENCES bookings (id),
    agent_user_id      BIGINT        NOT NULL REFERENCES users (id),
    level              INTEGER       NOT NULL CHECK (level >= 0),          -- 0 = the selling agent, 1 = their sponsor
    base_amount        NUMERIC(19, 2) NOT NULL CHECK (base_amount > 0),
    rate_percent       NUMERIC(5, 2) NOT NULL CHECK (rate_percent > 0 AND rate_percent <= 100),
    amount             NUMERIC(19, 2) NOT NULL CHECK (amount > 0),
    status             VARCHAR(10)   NOT NULL CHECK (status IN ('ACCRUED', 'APPROVED', 'PAID', 'CANCELLED')),
    team_id            BIGINT        REFERENCES teams (id),
    branch_id          BIGINT        REFERENCES branches (id),
    approved_by        BIGINT        REFERENCES users (id),
    approved_at        TIMESTAMPTZ,
    paid_by            BIGINT        REFERENCES users (id),
    paid_at            TIMESTAMPTZ,
    payout_reference   VARCHAR(100),
    created_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uk_commissions UNIQUE (booking_id, agent_user_id, level)
);
CREATE INDEX idx_commissions_agent  ON commissions (agent_user_id, status);
CREATE INDEX idx_commissions_status ON commissions (status, created_at);
