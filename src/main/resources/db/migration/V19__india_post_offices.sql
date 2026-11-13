-- =====================================================================
-- V19: India Post office directory
--
-- Every post office with its PIN code, district and state, from India
-- Post's All India Pincode Directory (data.gov.in, Government Open Data
-- License - India). Address and plot forms use it to fill state, district
-- and locality from a PIN and to refuse a PIN that does not exist or does
-- not belong to the chosen state.
--
-- The rows are not part of this migration: IndiaPostDirectoryLoader
-- bulk-loads them from classpath geo/india-post-offices.csv.gz on startup
-- whenever geo_datasets holds an older version.
-- =====================================================================

CREATE TABLE india_post_offices (
    id           BIGSERIAL     PRIMARY KEY,
    pincode      CHAR(6)       NOT NULL,
    office_name  VARCHAR(120)  NOT NULL,
    -- HO head office, PO sub office, BO branch office
    office_type  VARCHAR(2)    NOT NULL,
    delivery     BOOLEAN       NOT NULL,
    district     VARCHAR(80)   NOT NULL,
    state        VARCHAR(80)   NOT NULL,
    latitude     NUMERIC(9, 6),
    longitude    NUMERIC(9, 6)
);

CREATE INDEX idx_india_post_offices_pincode ON india_post_offices (pincode);
CREATE INDEX idx_india_post_offices_state_district ON india_post_offices (state, district);

-- Which version of each bundled reference dataset is loaded.
CREATE TABLE geo_datasets (
    name       VARCHAR(50)   PRIMARY KEY,
    version    VARCHAR(64)   NOT NULL,
    row_count  INTEGER       NOT NULL,
    loaded_at  TIMESTAMPTZ   NOT NULL DEFAULT now()
);
