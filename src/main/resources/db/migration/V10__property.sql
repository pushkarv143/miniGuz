-- =====================================================================
-- Phase 14: property v2.
--
-- Replaces the first plot tables (V4: plot_details / plotkyc / plot_media with
-- file paths in columns, time-based ids that could repeat, 33 string columns of
-- land checks). Those tables never held data and are dropped here.
-- =====================================================================

DROP TABLE IF EXISTS plot_media, plotkyc, plot_basic_details, plot_business_inventory, plot_details,
    land_verification, property_care_service CASCADE;
DROP SEQUENCE IF EXISTS plot_media_seq, plot_business_inventory_seq, land_verification_seq, property_care_service_seq;

CREATE SEQUENCE plot_code_seq START WITH 1;

-- ---------------------------------------------------------------------
-- Plots
-- ---------------------------------------------------------------------
CREATE TABLE plots (
    id                     BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid                   UUID          NOT NULL DEFAULT gen_random_uuid(),
    plot_code              VARCHAR(20)   NOT NULL,              -- PLT-26-000001 (from plot_code_seq)
    owner_user_id          BIGINT        NOT NULL REFERENCES users (id),
    registered_by_user_id  BIGINT        REFERENCES users (id), -- employee / agent for assisted onboarding
    team_id                BIGINT        REFERENCES teams (id),
    branch_id              BIGINT        REFERENCES branches (id),
    onboard_type           VARCHAR(10)   NOT NULL CHECK (onboard_type IN ('ONLINE', 'ASSISTED')),
    status                 VARCHAR(20)   NOT NULL CHECK (status IN ('DRAFT', 'KYC_SUBMITTED', 'VERIFIED', 'REJECTED',
                                                                    'LISTED', 'SOLD', 'WITHDRAWN')),
    title                  VARCHAR(150),
    description            TEXT,
    plot_type              VARCHAR(20)   NOT NULL CHECK (plot_type IN ('RESIDENTIAL', 'COMMERCIAL', 'AGRICULTURAL', 'INDUSTRIAL')),
    area                   NUMERIC(14, 2) NOT NULL CHECK (area > 0),
    area_unit              VARCHAR(10)   NOT NULL CHECK (area_unit IN ('SQ_METER', 'SQ_FT', 'GAJ', 'ACRE', 'HECTARE', 'BIGHA')),
    area_sq_m              NUMERIC(16, 2) NOT NULL CHECK (area_sq_m > 0), -- normalised, for search and price per area
    shape                  VARCHAR(12)   CHECK (shape IN ('RECTANGULAR', 'SQUARE', 'L_SHAPED', 'TRIANGULAR', 'IRREGULAR')),
    facing                 VARCHAR(2)    CHECK (facing IN ('N', 'S', 'E', 'W', 'NE', 'NW', 'SE', 'SW')),
    corner_plot            BOOLEAN       NOT NULL DEFAULT FALSE,
    road_width_ft          NUMERIC(6, 2) CHECK (road_width_ft > 0),
    -- Location
    address_line           VARCHAR(200),
    village                VARCHAR(100),
    tehsil                 VARCHAR(100),
    district               VARCHAR(100),
    state                  VARCHAR(100)  NOT NULL,
    country                VARCHAR(2)    NOT NULL DEFAULT 'IN',
    postal_code            VARCHAR(10),
    landmark               VARCHAR(200),
    latitude               NUMERIC(9, 6) CHECK (latitude BETWEEN -90 AND 90),
    longitude              NUMERIC(9, 6) CHECK (longitude BETWEEN -180 AND 180),
    -- Land records (khasra / khata / survey numbers identify the land in government records)
    khasra_number          VARCHAR(50),
    khata_number           VARCHAR(50),
    survey_number          VARCHAR(50),
    plot_number            VARCHAR(50),
    registry_number        VARCHAR(50),
    -- Money (INR, 2 decimals)
    asking_price           NUMERIC(19, 2) CHECK (asking_price >= 0),
    market_value           NUMERIC(19, 2) CHECK (market_value >= 0),
    government_rate        NUMERIC(19, 2) CHECK (government_rate >= 0),
    currency               VARCHAR(3)    NOT NULL DEFAULT 'INR',
    -- Verification
    kyc_submitted_at       TIMESTAMPTZ,
    verified_at            TIMESTAMPTZ,
    verified_by            BIGINT        REFERENCES users (id),
    rejection_reason       VARCHAR(500),
    version                BIGINT        NOT NULL DEFAULT 0,   -- optimistic locking
    created_at             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uk_plots_uuid UNIQUE (uuid),
    CONSTRAINT uk_plots_code UNIQUE (plot_code),
    CONSTRAINT ck_plots_lat_lng CHECK ((latitude IS NULL) = (longitude IS NULL))
);
CREATE INDEX idx_plots_owner          ON plots (owner_user_id);
CREATE INDEX idx_plots_registered_by  ON plots (registered_by_user_id);
CREATE INDEX idx_plots_status         ON plots (status, created_at);
CREATE INDEX idx_plots_team           ON plots (team_id);
CREATE INDEX idx_plots_branch         ON plots (branch_id);
CREATE INDEX idx_plots_location       ON plots (state, district);

-- Status changes, append-only (who moved the plot where, and why).
CREATE TABLE plot_status_history (
    id           BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    plot_id      BIGINT       NOT NULL REFERENCES plots (id) ON DELETE CASCADE,
    from_status  VARCHAR(20),
    to_status    VARCHAR(20)  NOT NULL,
    changed_by   BIGINT       REFERENCES users (id),
    reason       VARCHAR(500),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_plot_status_history_plot ON plot_status_history (plot_id, created_at);

-- ---------------------------------------------------------------------
-- KYC documents: one row per file (not one column per document type).
-- ---------------------------------------------------------------------
CREATE TABLE plot_documents (
    id                         BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    plot_id                    BIGINT       NOT NULL REFERENCES plots (id) ON DELETE CASCADE,
    type                       VARCHAR(30)  NOT NULL CHECK (type IN ('SALE_DEED', 'REGISTRY', 'MUTATION_CERTIFICATE',
                                                'TAX_RECEIPT', 'IDENTITY_PROOF', 'ADDRESS_PROOF',
                                                'ENCUMBRANCE_CERTIFICATE', 'NOC', 'POWER_OF_ATTORNEY', 'OTHER')),
    file_id                    UUID         NOT NULL REFERENCES stored_files (id),
    -- Identity proofs only: the number (Aadhaar / PAN...) encrypted (AES-GCM), plus its last 4 for display
    id_document_kind           VARCHAR(20)  CHECK (id_document_kind IN ('AADHAAR', 'PAN', 'PASSPORT', 'VOTER_ID',
                                                                         'DRIVING_LICENCE')),
    id_number_encrypted        TEXT,
    id_number_last4            VARCHAR(4),
    status                     VARCHAR(10)  NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED')),
    review_note                VARCHAR(500),
    reviewed_by                BIGINT       REFERENCES users (id),
    reviewed_at                TIMESTAMPTZ,
    uploaded_by                BIGINT       REFERENCES users (id),
    created_at                 TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_plot_documents_plot ON plot_documents (plot_id);

-- ---------------------------------------------------------------------
-- Photos and videos (site visits, listing gallery).
-- ---------------------------------------------------------------------
CREATE TABLE plot_media (
    id            BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    plot_id       BIGINT       NOT NULL REFERENCES plots (id) ON DELETE CASCADE,
    file_id       UUID         NOT NULL REFERENCES stored_files (id),
    kind          VARCHAR(5)   NOT NULL CHECK (kind IN ('IMAGE', 'VIDEO')),
    category      VARCHAR(30),                                -- FRONT, ROAD, BOUNDARY, AERIAL...
    caption       VARCHAR(200),
    is_cover      BOOLEAN      NOT NULL DEFAULT FALSE,
    sort_order    INTEGER      NOT NULL DEFAULT 0,
    latitude      NUMERIC(9, 6),
    longitude     NUMERIC(9, 6),
    uploaded_by   BIGINT       REFERENCES users (id),
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_plot_media_plot ON plot_media (plot_id, sort_order);
CREATE UNIQUE INDEX uk_plot_media_cover ON plot_media (plot_id) WHERE is_cover;

-- ---------------------------------------------------------------------
-- Land verification checklist (the original LandVerificationHelper's checks),
-- one row per check, so new checks need no schema change and each is auditable.
-- ---------------------------------------------------------------------
CREATE TABLE plot_verification_checks (
    id                BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    plot_id           BIGINT       NOT NULL REFERENCES plots (id) ON DELETE CASCADE,
    check_code        VARCHAR(50)  NOT NULL,
    result            VARCHAR(15)  NOT NULL CHECK (result IN ('PASS', 'FAIL', 'NOT_APPLICABLE')),
    note              VARCHAR(500),
    evidence_file_id  UUID         REFERENCES stored_files (id),
    checked_by        BIGINT       NOT NULL REFERENCES users (id),
    checked_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uk_plot_checks UNIQUE (plot_id, check_code)
);
