-- =====================================================================
-- Phase 11: Identity v2 - phone OTP sign-up / login, device PIN,
-- customer profiles, addresses and consents.
--
-- Brings back the original app's mobile-first flows (OTP sign-up, login
-- PIN, profile + address fields) on the IAM model, without the old
-- weaknesses: OTPs and PINs are hashed, expire, and are attempt-limited.
-- =====================================================================

-- ---------------------------------------------------------------------
-- Users: phone-only customers have no email; a verified phone is a login id
-- ---------------------------------------------------------------------
ALTER TABLE users ALTER COLUMN email DROP NOT NULL;
ALTER TABLE users ADD COLUMN phone_verified_at TIMESTAMPTZ;
ALTER TABLE users ADD CONSTRAINT ck_users_contact CHECK (email IS NOT NULL OR phone IS NOT NULL);
-- One live account per verified phone. Unverified numbers are contact data only.
CREATE UNIQUE INDEX uk_users_verified_phone ON users (phone)
    WHERE phone_verified_at IS NOT NULL AND deleted_at IS NULL;

ALTER TABLE user_sessions DROP CONSTRAINT IF EXISTS user_sessions_login_method_check;
ALTER TABLE user_sessions ADD CONSTRAINT user_sessions_login_method_check
    CHECK (login_method IN ('PASSWORD', 'GOOGLE', 'OTP', 'DEVICE_PIN'));

-- ---------------------------------------------------------------------
-- OTP challenges. One row per code sent; the code itself is never stored,
-- only HMAC-SHA256(server key, challenge id + code).
-- ---------------------------------------------------------------------
CREATE TABLE otp_challenges (
    id                 UUID         PRIMARY KEY,
    phone              VARCHAR(20)  NOT NULL,                 -- E.164, e.g. +919876543210
    purpose            VARCHAR(20)  NOT NULL CHECK (purpose IN ('LOGIN', 'VERIFY_PHONE')),
    user_id            BIGINT       REFERENCES users (id) ON DELETE CASCADE,  -- VERIFY_PHONE: who asked
    code_hash          VARCHAR(64)  NOT NULL,
    attempts           INTEGER      NOT NULL DEFAULT 0,
    expires_at         TIMESTAMPTZ  NOT NULL,
    verified_at        TIMESTAMPTZ,
    -- LOGIN for an unknown number: proof of the phone, exchanged once for an account
    signup_token_hash  VARCHAR(64),
    signup_expires_at  TIMESTAMPTZ,
    consumed_at        TIMESTAMPTZ,                           -- used, superseded or locked out
    ip_address         VARCHAR(45),
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uk_otp_challenges_signup_token UNIQUE (signup_token_hash)
);
CREATE INDEX idx_otp_challenges_phone   ON otp_challenges (phone, purpose, created_at DESC);
CREATE INDEX idx_otp_challenges_user_id ON otp_challenges (user_id);
CREATE INDEX idx_otp_challenges_created ON otp_challenges (created_at);

-- ---------------------------------------------------------------------
-- Trusted devices: the app's quick-login PIN (the old "M-PIN"), bound to
-- one device. Login needs the device secret (kept on the device) AND the PIN.
-- ---------------------------------------------------------------------
CREATE TABLE trusted_devices (
    id               UUID         PRIMARY KEY,
    user_id          BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    device_name      VARCHAR(100),
    secret_hash      VARCHAR(64)  NOT NULL,                   -- SHA-256 of a 256-bit random secret
    pin_hash         VARCHAR(255) NOT NULL,                   -- Argon2 / bcrypt (PasswordEncoder)
    failed_attempts  INTEGER      NOT NULL DEFAULT 0,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_used_at     TIMESTAMPTZ,
    revoked_at       TIMESTAMPTZ,
    revoke_reason    VARCHAR(30)
);
CREATE INDEX idx_trusted_devices_user_id ON trusted_devices (user_id);

-- ---------------------------------------------------------------------
-- Customer profile (1:1 with users): personal details and preferences
-- from the original UserDetails / UserProfile.
-- ---------------------------------------------------------------------
CREATE TABLE customer_profiles (
    user_id                BIGINT       PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    date_of_birth          DATE,
    gender                 VARCHAR(10)  CHECK (gender IN ('MALE', 'FEMALE', 'OTHER')),
    marital_status         VARCHAR(10)  CHECK (marital_status IN ('SINGLE', 'MARRIED', 'DIVORCED', 'WIDOWED')),
    occupation             VARCHAR(100),
    whatsapp_no            VARCHAR(20),
    alternate_no           VARCHAR(20),
    preferred_language     VARCHAR(10)  NOT NULL DEFAULT 'en',
    intent                 VARCHAR(10)  CHECK (intent IN ('BUYER', 'SELLER', 'BOTH')),
    signup_channel         VARCHAR(20)  NOT NULL DEFAULT 'WEB' CHECK (signup_channel IN ('WEB', 'APP', 'ADMIN_PANEL')),
    onboarded_by_user_id   BIGINT       REFERENCES users (id),
    budget_min             NUMERIC(19, 2),
    budget_max             NUMERIC(19, 2),
    investment_categories  VARCHAR(30)[] NOT NULL DEFAULT '{}',   -- RESIDENTIAL, COMMERCIAL, AGRICULTURAL, ...
    preferred_markets      VARCHAR(50)[] NOT NULL DEFAULT '{}',   -- e.g. JAIPUR, DUBAI
    created_at             TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at             TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_customer_profiles_budget CHECK (budget_min IS NULL OR budget_max IS NULL OR budget_min <= budget_max)
);
CREATE INDEX idx_customer_profiles_onboarded_by ON customer_profiles (onboarded_by_user_id);

-- ---------------------------------------------------------------------
-- Addresses (many per user; the old Address was one per user)
-- ---------------------------------------------------------------------
CREATE TABLE addresses (
    id            BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id       BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    type          VARCHAR(10)  NOT NULL CHECK (type IN ('HOME', 'OFFICE', 'KYC', 'OTHER')),
    line1         VARCHAR(200) NOT NULL,
    line2         VARCHAR(200),
    village       VARCHAR(100),
    tehsil        VARCHAR(100),
    city          VARCHAR(100),
    district      VARCHAR(100),
    state         VARCHAR(100) NOT NULL,
    country       VARCHAR(2)   NOT NULL DEFAULT 'IN',          -- ISO 3166-1 alpha-2
    postal_code   VARCHAR(10),
    landmark      VARCHAR(200),
    latitude      NUMERIC(9, 6) CHECK (latitude BETWEEN -90 AND 90),
    longitude     NUMERIC(9, 6) CHECK (longitude BETWEEN -180 AND 180),
    is_primary    BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_addresses_user_id ON addresses (user_id);
CREATE UNIQUE INDEX uk_addresses_primary ON addresses (user_id) WHERE is_primary;

-- ---------------------------------------------------------------------
-- Consents (DPDP Act): append-only; the latest row per type is current.
-- ---------------------------------------------------------------------
CREATE TABLE consents (
    id          BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id     BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    type        VARCHAR(20)  NOT NULL CHECK (type IN ('TERMS', 'PRIVACY', 'MARKETING')),
    version     VARCHAR(20)  NOT NULL,
    granted     BOOLEAN      NOT NULL,
    ip_address  VARCHAR(45),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_consents_user_type ON consents (user_id, type, created_at DESC);

-- Existing customers get an (empty) profile so every customer has one.
INSERT INTO customer_profiles (user_id)
SELECT id FROM users WHERE user_type = 'CUSTOMER';
