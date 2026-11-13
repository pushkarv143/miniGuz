-- =====================================================================
-- Phase 10: plots move onto the IAM `users` table; legacy user tables go.
--
-- Before this, the plot tables were created by Hibernate (ddl-auto=update)
-- and linked to the legacy public_user table, whose plaintext PIN/OTP auth
-- has been retired. Nothing real was stored in them (all were empty), so
-- they are dropped and recreated here, and Flyway now owns every table.
-- =====================================================================

-- ---------------------------------------------------------------------
-- Legacy user model (replaced by users / roles / permissions)
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS address, public_user, user_details, login_details, channel_user, user_profile CASCADE;
-- Leftovers of the pre-IAM role seeder (replaced by roles / permissions / role_permissions / user_roles).
DROP TABLE IF EXISTS permission, roles_permissions, user_role CASCADE;

-- ---------------------------------------------------------------------
-- Old Hibernate-managed plot tables (owner_id -> public_user)
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS plot_media, plotkyc, plot_basic_details, plot_business_inventory, plot_details,
    land_verification, property_care_service CASCADE;
DROP SEQUENCE IF EXISTS plot_media_seq, plot_business_inventory_seq, land_verification_seq, property_care_service_seq;

-- Hibernate pooled id generators (allocationSize 50).
CREATE SEQUENCE plot_media_seq              START WITH 1 INCREMENT BY 50;
CREATE SEQUENCE plot_business_inventory_seq START WITH 1 INCREMENT BY 50;
CREATE SEQUENCE land_verification_seq       START WITH 1 INCREMENT BY 50;
CREATE SEQUENCE property_care_service_seq   START WITH 1 INCREMENT BY 50;

-- ---------------------------------------------------------------------
-- Plots
-- ---------------------------------------------------------------------
CREATE TABLE plot_details (
    custom_plot_id           VARCHAR(255) PRIMARY KEY,
    -- Ownership / scope: OWN = owner, TEAM / BRANCH = the registering employee's team / branch.
    owner_user_id            BIGINT       NOT NULL REFERENCES users (id),
    registered_by_user_id    BIGINT       REFERENCES users (id),
    team_id                  BIGINT       REFERENCES teams (id),
    branch_id                BIGINT       REFERENCES branches (id),
    plot_number              VARCHAR(255),
    plot_name                VARCHAR(255),
    area                     NUMERIC(38, 2),
    area_unit                VARCHAR(255) CHECK (area_unit IN ('SQ_METER', 'ACRE', 'SQ_FT', 'GAJ', 'HECTARE', 'BIGHAE')),
    plot_type                VARCHAR(255) CHECK (plot_type IN ('COMMERCIAL', 'RESIDENTIAL', 'AGRICULTURAL', 'INDUSTRIAL')),
    seller_commission_value  NUMERIC(38, 2),
    commission_type          VARCHAR(255),
    seller_asking_price      NUMERIC(38, 2),
    market_value_price       NUMERIC(38, 2),
    government_rate          NUMERIC(38, 2),
    negotiation_price        NUMERIC(38, 2),
    final_selling_price      NUMERIC(38, 2),
    discounted_price         NUMERIC(38, 2),
    agent_commission         NUMERIC(38, 2),
    business_commission      NUMERIC(38, 2),
    onboard_type             VARCHAR(255),
    created_on               TIMESTAMP(6),
    updated_on               TIMESTAMP(6),
    created_by               VARCHAR(255),
    updated_by               VARCHAR(255),
    plot_status              VARCHAR(255)
);
CREATE INDEX idx_plot_details_owner_user_id         ON plot_details (owner_user_id);
CREATE INDEX idx_plot_details_registered_by_user_id ON plot_details (registered_by_user_id);
CREATE INDEX idx_plot_details_team_id               ON plot_details (team_id);
CREATE INDEX idx_plot_details_branch_id             ON plot_details (branch_id);

CREATE TABLE plot_basic_details (
    custom_plot_id  VARCHAR(255) PRIMARY KEY REFERENCES plot_details (custom_plot_id) ON DELETE CASCADE
);

CREATE TABLE plot_business_inventory (
    plot_inventory_id  BIGINT PRIMARY KEY,
    custom_plot_id     VARCHAR(255) REFERENCES plot_details (custom_plot_id) ON DELETE CASCADE
);
CREATE INDEX idx_plot_business_inventory_plot ON plot_business_inventory (custom_plot_id);

CREATE TABLE plotkyc (
    custom_plot_id                             VARCHAR(255) PRIMARY KEY REFERENCES plot_details (custom_plot_id) ON DELETE CASCADE,
    current_owner_name                         VARCHAR(255),
    previous_owner_name                        VARCHAR(255),
    country_code                               VARCHAR(255),
    state_code                                 VARCHAR(255),
    district_code                              VARCHAR(255),
    tehsil_or_subdivision_or_anchal_or_circle  VARCHAR(255),
    village_name_or_ward                       VARCHAR(255),
    mouza_or_halka_or_panchayat_or_block       VARCHAR(255),
    khata_number                               VARCHAR(255),
    survey_number                              VARCHAR(255),
    khasra_number                              VARCHAR(255),
    plot_number                                VARCHAR(255),
    subplot_number                             VARCHAR(255),
    plotregistorynumber                        VARCHAR(255),
    plot_unique_key                            VARCHAR(255),
    identity_proof_type                        VARCHAR(255),
    identity_proof_document_path               VARCHAR(255),
    address_proof_type                         VARCHAR(255),
    address_proof_document_path                VARCHAR(255),
    sale_deed_path                             VARCHAR(255),
    registry_document_path                     VARCHAR(255),
    mutation_certificate_path                  VARCHAR(255),
    tax_receipt_path                           VARCHAR(255),
    kyc_status                                 VARCHAR(255),
    created_at                                 TIMESTAMP(6),
    updated_at                                 TIMESTAMP(6),
    num_of_image_media_allow                   INTEGER NOT NULL DEFAULT 0,
    num_of_video_media_allow                   INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE plot_media (
    media_id             BIGINT PRIMARY KEY,
    plot_kyc_id          VARCHAR(255) REFERENCES plotkyc (custom_plot_id) ON DELETE CASCADE,
    media_url            VARCHAR(255),
    media_type           VARCHAR(255),
    is_cover_image       VARCHAR(255),
    category             VARCHAR(255),
    uploaded_by_user_id  BIGINT REFERENCES users (id),
    created_on           TIMESTAMP(6),
    gps_location         VARCHAR(255)
);
CREATE INDEX idx_plot_media_plot_kyc_id ON plot_media (plot_kyc_id);

-- ---------------------------------------------------------------------
-- Not exposed by any API yet; created so Hibernate can validate the mapping.
-- ---------------------------------------------------------------------
CREATE TABLE land_verification (
    property_verification_id  BIGINT PRIMARY KEY
);

CREATE TABLE property_care_service (
    property_care_id       BIGINT PRIMARY KEY,
    contract_start_date    DATE,
    contract_end_date      DATE,
    created_on             TIMESTAMP(6),
    updated_on             TIMESTAMP(6),
    last_inspection_date   TIMESTAMP(6),
    next_inspection_date   TIMESTAMP(6),
    geo_location           VARCHAR(255),
    inspection_agent_code  VARCHAR(255),
    inspection_remark      VARCHAR(255),
    iskyccomplete          VARCHAR(255),
    plot_area              VARCHAR(255),
    plot_number            VARCHAR(255),
    plot_shape             VARCHAR(255),
    property_type          VARCHAR(255) CHECK (property_type IN ('COMMERCIAL', 'RESIDENTIAL', 'AGRICULTURAL', 'INDUSTRIAL')),
    service_plan           VARCHAR(255) CHECK (service_plan IN ('BASIC', 'STANDARD', 'PREMIUM', 'ENTERPRISE')),
    shared_with_owner      VARCHAR(255),
    status                 VARCHAR(255) CHECK (status IN ('ACTIVE', 'EXPIRED', 'PENDING', 'CANCELLED'))
);
