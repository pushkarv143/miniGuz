-- =====================================================================
-- Phase 12: agent network and referrals.
--
-- From the original app: agents onboard sub-agents (the "createdBy" chain),
-- new agents wait in a DRAFT/approval queue, agents see their sub-agents,
-- customers have referral codes. Here an agent is a BACK_OFFICE user with the
-- SALES_AGENT role plus this profile.
-- =====================================================================

CREATE SEQUENCE agent_code_seq START WITH 1001;

CREATE TABLE agent_profiles (
    user_id           BIGINT        PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    agent_code        VARCHAR(20)   NOT NULL,                    -- AG001001: shown to customers, used for attribution
    sponsor_user_id   BIGINT        REFERENCES users (id),       -- the agent who brought this agent in
    -- Materialized path of user ids from the root agent down to this one: '/12/45/78/'.
    -- "Everyone under me" = path LIKE '/12/45/%' (prefix index below), at any depth.
    path              VARCHAR(1000) NOT NULL,
    depth             INTEGER       NOT NULL CHECK (depth >= 0),
    status            VARCHAR(20)   NOT NULL CHECK (status IN ('PENDING_APPROVAL', 'ACTIVE', 'SUSPENDED', 'REJECTED')),
    commission_rate   NUMERIC(5, 2) CHECK (commission_rate BETWEEN 0 AND 100),  -- % of the sale; null = plan default
    created_by        BIGINT        REFERENCES users (id),
    approved_by       BIGINT        REFERENCES users (id),
    approved_at       TIMESTAMPTZ,
    rejection_reason  VARCHAR(500),
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uk_agent_profiles_code UNIQUE (agent_code),
    CONSTRAINT uk_agent_profiles_path UNIQUE (path)
);
CREATE INDEX idx_agent_profiles_path    ON agent_profiles (path varchar_pattern_ops);
CREATE INDEX idx_agent_profiles_sponsor ON agent_profiles (sponsor_user_id);
CREATE INDEX idx_agent_profiles_status  ON agent_profiles (status, created_at);

-- ---------------------------------------------------------------------
-- Referrals: every customer can invite others with a personal code.
-- ---------------------------------------------------------------------
CREATE TABLE referral_codes (
    code           VARCHAR(16)  PRIMARY KEY,
    owner_user_id  BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    max_uses       INTEGER      CHECK (max_uses > 0),           -- null = unlimited (old noOfRefAllowed)
    used_count     INTEGER      NOT NULL DEFAULT 0,
    active         BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uk_referral_codes_owner UNIQUE (owner_user_id)
);

CREATE TABLE referrals (
    id                BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    referrer_user_id  BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    referred_user_id  BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    code              VARCHAR(16)  NOT NULL,
    -- PENDING until the referred customer's first successful payment (phase 17), then rewarded (phase 18)
    status            VARCHAR(20)  NOT NULL CHECK (status IN ('PENDING', 'QUALIFIED', 'REWARDED', 'REJECTED')),
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    qualified_at      TIMESTAMPTZ,
    rewarded_at       TIMESTAMPTZ,
    CONSTRAINT uk_referrals_referred UNIQUE (referred_user_id),
    CONSTRAINT ck_referrals_not_self CHECK (referrer_user_id <> referred_user_id)
);
CREATE INDEX idx_referrals_referrer ON referrals (referrer_user_id, created_at DESC);
