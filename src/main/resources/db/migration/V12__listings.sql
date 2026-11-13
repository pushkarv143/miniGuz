-- =====================================================================
-- Phase 15: listings and search.
--
-- A verified plot is published as a listing, sold whole (one unit) or split
-- into units for several buyers (the original allowedUserPerPlot / per-user
-- area and amount). Units carry their own status and a version column, so
-- two buyers can never reserve the same unit (phase 16).
-- =====================================================================

CREATE SEQUENCE listing_code_seq START WITH 1;

CREATE TABLE listings (
    id               BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uuid             UUID          NOT NULL DEFAULT gen_random_uuid(),
    listing_code     VARCHAR(20)   NOT NULL,                     -- LST-26-000001
    plot_id          BIGINT        NOT NULL REFERENCES plots (id),
    status           VARCHAR(12)   NOT NULL CHECK (status IN ('DRAFT', 'PUBLISHED', 'PAUSED', 'SOLD_OUT', 'CLOSED')),
    sale_mode        VARCHAR(6)    NOT NULL CHECK (sale_mode IN ('WHOLE', 'SHARED')),
    title            VARCHAR(150)  NOT NULL,
    description      TEXT,
    -- Denormalised from the plot for search (the plot is frozen once verified)
    plot_type        VARCHAR(20)   NOT NULL,
    area_sq_m        NUMERIC(16, 2) NOT NULL,
    village          VARCHAR(100),
    district         VARCHAR(100),
    state            VARCHAR(100)  NOT NULL,
    latitude         NUMERIC(9, 6),
    longitude        NUMERIC(9, 6),
    -- Ownership / reach
    seller_user_id   BIGINT        NOT NULL REFERENCES users (id),   -- the plot owner
    agent_user_id    BIGINT        REFERENCES users (id),           -- agent who brought the plot
    team_id          BIGINT        REFERENCES teams (id),
    branch_id        BIGINT        REFERENCES branches (id),
    -- Money
    currency         VARCHAR(3)    NOT NULL DEFAULT 'INR',
    token_percent    NUMERIC(5, 2) NOT NULL DEFAULT 10 CHECK (token_percent > 0 AND token_percent <= 100),
    -- Full-text search over the public text of the listing
    search_vector    TSVECTOR GENERATED ALWAYS AS (to_tsvector('simple',
                         coalesce(title, '') || ' ' || coalesce(description, '') || ' ' || coalesce(village, '') || ' '
                         || coalesce(district, '') || ' ' || coalesce(state, ''))) STORED,
    published_at     TIMESTAMPTZ,
    closed_at        TIMESTAMPTZ,
    created_by       BIGINT        NOT NULL REFERENCES users (id),
    version          BIGINT        NOT NULL DEFAULT 0,
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uk_listings_uuid UNIQUE (uuid),
    CONSTRAINT uk_listings_code UNIQUE (listing_code)
);
-- At most one open listing per plot.
CREATE UNIQUE INDEX uk_listings_open_plot ON listings (plot_id) WHERE status IN ('DRAFT', 'PUBLISHED', 'PAUSED');
CREATE INDEX idx_listings_search   ON listings USING GIN (search_vector);
CREATE INDEX idx_listings_browse   ON listings (status, state, district, published_at DESC);
CREATE INDEX idx_listings_geo      ON listings (latitude, longitude) WHERE status = 'PUBLISHED';
CREATE INDEX idx_listings_team     ON listings (team_id);
CREATE INDEX idx_listings_branch   ON listings (branch_id);

CREATE TABLE listing_units (
    id                BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    listing_id        BIGINT        NOT NULL REFERENCES listings (id) ON DELETE CASCADE,
    unit_no           INTEGER       NOT NULL CHECK (unit_no > 0),
    label             VARCHAR(50),
    area_sq_m         NUMERIC(16, 2) NOT NULL CHECK (area_sq_m > 0),
    price             NUMERIC(19, 2) NOT NULL CHECK (price > 0),
    status            VARCHAR(10)   NOT NULL CHECK (status IN ('AVAILABLE', 'HELD', 'BOOKED', 'SOLD')),
    held_by_user_id   BIGINT        REFERENCES users (id),
    held_until        TIMESTAMPTZ,
    version           BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT uk_listing_units_no UNIQUE (listing_id, unit_no),
    CONSTRAINT ck_listing_units_hold CHECK ((status = 'HELD') = (held_until IS NOT NULL))
);
CREATE INDEX idx_listing_units_listing ON listing_units (listing_id, status);
CREATE INDEX idx_listing_units_expired ON listing_units (held_until) WHERE status = 'HELD';

-- Saved listings (PROPERTY_FAVORITE).
CREATE TABLE favorites (
    user_id     BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    listing_id  BIGINT       NOT NULL REFERENCES listings (id) ON DELETE CASCADE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, listing_id)
);

-- Questions from customers about a listing; they become leads for the sales team.
CREATE TABLE inquiries (
    id                    BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    listing_id            BIGINT       NOT NULL REFERENCES listings (id) ON DELETE CASCADE,
    customer_user_id      BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    message               VARCHAR(2000) NOT NULL,
    status                VARCHAR(10)  NOT NULL DEFAULT 'NEW' CHECK (status IN ('NEW', 'CONTACTED', 'CLOSED')),
    assigned_to_user_id   BIGINT       REFERENCES users (id),
    team_id               BIGINT       REFERENCES teams (id),
    branch_id             BIGINT       REFERENCES branches (id),
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_inquiries_customer ON inquiries (customer_user_id, created_at DESC);
CREATE INDEX idx_inquiries_assigned ON inquiries (assigned_to_user_id, status);
CREATE INDEX idx_inquiries_listing  ON inquiries (listing_id);
