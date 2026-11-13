-- One-time codes handed to the frontend after a successful Google sign-in.
-- The browser lands on the frontend with #code=...; the frontend exchanges it
-- (POST /api/v1/auth/google/exchange) for tokens. Short-lived, single use, hashed.
CREATE TABLE oauth_login_codes (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id     BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash  VARCHAR(64) NOT NULL,
    expires_at  TIMESTAMPTZ NOT NULL,
    used_at     TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uk_oauth_login_codes_hash UNIQUE (token_hash)
);
CREATE INDEX idx_oauth_login_codes_user_id ON oauth_login_codes (user_id);
