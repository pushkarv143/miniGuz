-- =====================================================================
-- IAM (Identity & Access Management) schema
-- Authentication, RBAC, user-level permissions, sessions, audit.
--
-- Conventions
--   * All timestamps are timestamptz (UTC).
--   * Tokens (refresh, verification, reset, invitation) are stored as
--     SHA-256 hex hashes only - never the raw token.
--   * Users are soft-deleted (status = DELETED + deleted_at).
-- =====================================================================

-- ---------------------------------------------------------------------
-- Organization structure (used by TEAM / BRANCH permission scopes)
-- ---------------------------------------------------------------------
CREATE TABLE branches (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code        VARCHAR(32)  NOT NULL,
    name        VARCHAR(128) NOT NULL,
    status      VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'INACTIVE')),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uk_branches_code UNIQUE (code)
);

CREATE TABLE teams (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    branch_id   BIGINT       NOT NULL REFERENCES branches (id),
    name        VARCHAR(128) NOT NULL,
    status      VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'INACTIVE')),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uk_teams_branch_name UNIQUE (branch_id, name)
);

-- ---------------------------------------------------------------------
-- Users
-- ---------------------------------------------------------------------
CREATE TABLE users (
    id                     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid                   UUID         NOT NULL DEFAULT gen_random_uuid(),
    first_name             VARCHAR(100) NOT NULL,
    last_name              VARCHAR(100),
    email                  VARCHAR(254) NOT NULL,
    phone                  VARCHAR(20),
    password_hash          VARCHAR(255),          -- NULL for Google-only accounts / pending invitations
    user_type              VARCHAR(20)  NOT NULL CHECK (user_type IN ('CUSTOMER', 'BACK_OFFICE', 'SYSTEM')),
    status                 VARCHAR(30)  NOT NULL CHECK (status IN ('PENDING_INVITATION', 'ACTIVE', 'INACTIVE',
                                                                   'LOCKED', 'SUSPENDED', 'DELETED')),
    email_verified         BOOLEAN      NOT NULL DEFAULT FALSE,
    email_verified_at      TIMESTAMPTZ,
    failed_login_attempts  INTEGER      NOT NULL DEFAULT 0,
    locked_until           TIMESTAMPTZ,           -- temporary brute-force lock
    force_password_change  BOOLEAN      NOT NULL DEFAULT FALSE,
    password_changed_at    TIMESTAMPTZ,
    token_version          INTEGER      NOT NULL DEFAULT 0,  -- bump to invalidate all access tokens
    branch_id              BIGINT       REFERENCES branches (id),
    team_id                BIGINT       REFERENCES teams (id),
    last_login_at          TIMESTAMPTZ,
    created_by             BIGINT       REFERENCES users (id),
    created_at             TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at             TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at             TIMESTAMPTZ,
    CONSTRAINT uk_users_uuid UNIQUE (uuid)
);
-- Emails are stored lower-cased by the application; the index enforces it case-insensitively anyway.
CREATE UNIQUE INDEX uk_users_email ON users (lower(email));
CREATE INDEX idx_users_status    ON users (status);
CREATE INDEX idx_users_user_type ON users (user_type);
CREATE INDEX idx_users_branch_id ON users (branch_id);
CREATE INDEX idx_users_team_id   ON users (team_id);
CREATE INDEX idx_users_created_at ON users (created_at);

-- ---------------------------------------------------------------------
-- RBAC
-- ---------------------------------------------------------------------
CREATE TABLE roles (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name         VARCHAR(64)  NOT NULL,
    description  VARCHAR(255),
    user_type    VARCHAR(20)  NOT NULL CHECK (user_type IN ('CUSTOMER', 'BACK_OFFICE', 'SYSTEM')),
    status       VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'INACTIVE')),
    system_role  BOOLEAN      NOT NULL DEFAULT FALSE,  -- seeded; cannot be deleted/renamed
    privileged   BOOLEAN      NOT NULL DEFAULT FALSE,  -- assigning/managing holders needs USER_PRIVILEGED_MANAGE
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uk_roles_name UNIQUE (name)
);

CREATE TABLE permissions (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code         VARCHAR(64)  NOT NULL,   -- RESOURCE_ACTION, e.g. PROPERTY_UPDATE
    name         VARCHAR(128) NOT NULL,
    module       VARCHAR(32)  NOT NULL,   -- USER, ROLE, PROPERTY, LEAD, ...
    action       VARCHAR(32)  NOT NULL,
    description  VARCHAR(255),
    status       VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'INACTIVE')),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uk_permissions_code UNIQUE (code)
);
CREATE INDEX idx_permissions_module ON permissions (module);

CREATE TABLE user_roles (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id     BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role_id     BIGINT      NOT NULL REFERENCES roles (id) ON DELETE CASCADE,
    created_by  BIGINT      REFERENCES users (id),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uk_user_roles UNIQUE (user_id, role_id)
);
CREATE INDEX idx_user_roles_user_id ON user_roles (user_id);
CREATE INDEX idx_user_roles_role_id ON user_roles (role_id);

CREATE TABLE role_permissions (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    role_id        BIGINT      NOT NULL REFERENCES roles (id) ON DELETE CASCADE,
    permission_id  BIGINT      NOT NULL REFERENCES permissions (id) ON DELETE CASCADE,
    scope          VARCHAR(10) NOT NULL DEFAULT 'ALL' CHECK (scope IN ('OWN', 'TEAM', 'BRANCH', 'ALL')),
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uk_role_permissions UNIQUE (role_id, permission_id)
);
CREATE INDEX idx_role_permissions_role_id       ON role_permissions (role_id);
CREATE INDEX idx_role_permissions_permission_id ON role_permissions (permission_id);

-- User-level overrides. Resolution: USER DENY > USER ALLOW > ROLE ALLOW > default DENY.
CREATE TABLE user_permissions (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id        BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    permission_id  BIGINT      NOT NULL REFERENCES permissions (id) ON DELETE CASCADE,
    effect         VARCHAR(5)  NOT NULL CHECK (effect IN ('ALLOW', 'DENY')),
    scope          VARCHAR(10) CHECK (scope IN ('OWN', 'TEAM', 'BRANCH', 'ALL')),  -- only meaningful for ALLOW
    created_by     BIGINT      REFERENCES users (id),
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uk_user_permissions UNIQUE (user_id, permission_id)
);
CREATE INDEX idx_user_permissions_user_id       ON user_permissions (user_id);
CREATE INDEX idx_user_permissions_permission_id ON user_permissions (permission_id);

-- ---------------------------------------------------------------------
-- Sessions & refresh tokens
-- One session row = one device login = one refresh-token family.
-- ---------------------------------------------------------------------
CREATE TABLE user_sessions (
    id                  UUID         PRIMARY KEY,
    user_id             BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    refresh_token_hash  VARCHAR(64)  NOT NULL,   -- hash of the CURRENT refresh token
    login_method        VARCHAR(20)  NOT NULL CHECK (login_method IN ('PASSWORD', 'GOOGLE')),
    device_id           VARCHAR(128),
    device_name         VARCHAR(255),
    ip_address          VARCHAR(45),
    user_agent          VARCHAR(512),
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_used_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    expires_at          TIMESTAMPTZ  NOT NULL,
    revoked_at          TIMESTAMPTZ,
    revoke_reason       VARCHAR(40),
    CONSTRAINT uk_user_sessions_refresh_token_hash UNIQUE (refresh_token_hash)
);
CREATE INDEX idx_user_sessions_user_id ON user_sessions (user_id);

-- Every refresh token that has already been rotated out. Presenting one of
-- these again means the token was stolen/replayed -> revoke the whole session.
CREATE TABLE rotated_refresh_tokens (
    token_hash  VARCHAR(64)  PRIMARY KEY,
    session_id  UUID         NOT NULL REFERENCES user_sessions (id) ON DELETE CASCADE,
    rotated_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_rotated_refresh_tokens_session_id ON rotated_refresh_tokens (session_id);

-- ---------------------------------------------------------------------
-- External identity providers (Google)
-- ---------------------------------------------------------------------
CREATE TABLE oauth_accounts (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id           BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    provider          VARCHAR(20)  NOT NULL CHECK (provider IN ('GOOGLE')),
    provider_user_id  VARCHAR(255) NOT NULL,
    provider_email    VARCHAR(254),
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_login_at     TIMESTAMPTZ,
    CONSTRAINT uk_oauth_accounts_provider_user UNIQUE (provider, provider_user_id),
    CONSTRAINT uk_oauth_accounts_user_provider UNIQUE (user_id, provider)
);

-- ---------------------------------------------------------------------
-- One-time tokens (single use, expiring, hashed)
-- ---------------------------------------------------------------------
CREATE TABLE email_verification_tokens (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id     BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash  VARCHAR(64) NOT NULL,
    expires_at  TIMESTAMPTZ NOT NULL,
    used_at     TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uk_email_verification_tokens_hash UNIQUE (token_hash)
);
CREATE INDEX idx_email_verification_tokens_user_id ON email_verification_tokens (user_id);

CREATE TABLE password_reset_tokens (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id       BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash    VARCHAR(64) NOT NULL,
    expires_at    TIMESTAMPTZ NOT NULL,
    used_at       TIMESTAMPTZ,
    requested_ip  VARCHAR(45),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uk_password_reset_tokens_hash UNIQUE (token_hash)
);
CREATE INDEX idx_password_reset_tokens_user_id ON password_reset_tokens (user_id);

CREATE TABLE invitation_tokens (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id     BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash  VARCHAR(64) NOT NULL,
    expires_at  TIMESTAMPTZ NOT NULL,
    used_at     TIMESTAMPTZ,
    created_by  BIGINT      REFERENCES users (id),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uk_invitation_tokens_hash UNIQUE (token_hash)
);
CREATE INDEX idx_invitation_tokens_user_id ON invitation_tokens (user_id);

-- Previous password hashes, to block password reuse.
CREATE TABLE password_history (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id        BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    password_hash  VARCHAR(255) NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_password_history_user_id ON password_history (user_id, created_at DESC);

-- ---------------------------------------------------------------------
-- Security telemetry
-- ---------------------------------------------------------------------
CREATE TABLE login_attempts (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id         BIGINT       REFERENCES users (id) ON DELETE SET NULL,
    email           VARCHAR(254),
    login_method    VARCHAR(20)  NOT NULL,
    success         BOOLEAN      NOT NULL,
    failure_reason  VARCHAR(40),
    ip_address      VARCHAR(45),
    user_agent      VARCHAR(512),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_login_attempts_user_id    ON login_attempts (user_id, created_at DESC);
CREATE INDEX idx_login_attempts_email      ON login_attempts (lower(email), created_at DESC);
CREATE INDEX idx_login_attempts_ip_address ON login_attempts (ip_address, created_at DESC);

-- Never store passwords or raw tokens in old_value / new_value.
CREATE TABLE audit_logs (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_user_id  BIGINT       REFERENCES users (id) ON DELETE SET NULL,
    action         VARCHAR(50)  NOT NULL,
    entity_type    VARCHAR(50),
    entity_id      VARCHAR(64),
    old_value      JSONB,
    new_value      JSONB,
    ip_address     VARCHAR(45),
    user_agent     VARCHAR(512),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_audit_logs_actor      ON audit_logs (actor_user_id, created_at DESC);
CREATE INDEX idx_audit_logs_entity     ON audit_logs (entity_type, entity_id);
CREATE INDEX idx_audit_logs_action     ON audit_logs (action, created_at DESC);
CREATE INDEX idx_audit_logs_created_at ON audit_logs (created_at DESC);
