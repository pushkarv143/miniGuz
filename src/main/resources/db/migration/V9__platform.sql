-- =====================================================================
-- Phase 13: platform building blocks shared by every business module.
-- =====================================================================

-- ---------------------------------------------------------------------
-- Stored files (KYC documents, plot media, inspection photos...).
-- Bytes live in object storage / a private directory, never under the web
-- root; this row is the only way to find them, so access always goes through
-- the owning module's authorization check.
-- ---------------------------------------------------------------------
CREATE TABLE stored_files (
    id              UUID         PRIMARY KEY,
    owner_user_id   BIGINT       REFERENCES users (id),          -- uploader
    purpose         VARCHAR(30)  NOT NULL,                        -- KYC_DOCUMENT, PLOT_MEDIA, ...
    original_name   VARCHAR(255),
    content_type    VARCHAR(100) NOT NULL,                        -- detected from the bytes, not the client
    size_bytes      BIGINT       NOT NULL CHECK (size_bytes >= 0),
    sha256          VARCHAR(64)  NOT NULL,
    storage_key     VARCHAR(300) NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at      TIMESTAMPTZ,
    CONSTRAINT uk_stored_files_key UNIQUE (storage_key)
);
CREATE INDEX idx_stored_files_owner ON stored_files (owner_user_id, created_at DESC);

-- ---------------------------------------------------------------------
-- Transactional outbox: side effects of a business change (notifications,
-- rewards, search indexing...) are written in the same transaction and
-- delivered afterwards with retries - never lost, never sent for a rollback.
-- ---------------------------------------------------------------------
CREATE TABLE outbox_events (
    id               BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    event_type       VARCHAR(60)  NOT NULL,
    aggregate_type   VARCHAR(40)  NOT NULL,
    aggregate_id     VARCHAR(64)  NOT NULL,
    payload          JSONB        NOT NULL,
    status           VARCHAR(10)  NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'DONE', 'DEAD')),
    attempts         INTEGER      NOT NULL DEFAULT 0,
    next_attempt_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_error       VARCHAR(1000),
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    processed_at     TIMESTAMPTZ
);
-- The dispatcher's query: due, pending events in order.
CREATE INDEX idx_outbox_events_due ON outbox_events (next_attempt_at, id) WHERE status = 'PENDING';
CREATE INDEX idx_outbox_events_aggregate ON outbox_events (aggregate_type, aggregate_id);

-- ---------------------------------------------------------------------
-- Idempotency keys for money endpoints: a retried request (network glitch,
-- double click) returns the first result instead of charging twice.
-- ---------------------------------------------------------------------
CREATE TABLE idempotency_keys (
    user_id          BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    idempotency_key  VARCHAR(100) NOT NULL,
    request_hash     VARCHAR(64)  NOT NULL,
    status           VARCHAR(12)  NOT NULL CHECK (status IN ('IN_PROGRESS', 'COMPLETED')),
    response_body    TEXT,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, idempotency_key)
);
CREATE INDEX idx_idempotency_keys_created ON idempotency_keys (created_at);
