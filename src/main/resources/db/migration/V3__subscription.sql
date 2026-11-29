-- Subscriptions: what a user wants to get. The table app_user comes in M5 and the table channel in M4.
-- The foreign keys and the table subscription_channel come with them.
CREATE TABLE subscription (
    id            BIGSERIAL PRIMARY KEY,
    user_id       BIGINT      NOT NULL,
    name          TEXT        NOT NULL,
    alert_type    TEXT        NOT NULL,
    source_id     BIGINT      REFERENCES source (id) ON DELETE CASCADE,
    keywords      TEXT[]      NOT NULL DEFAULT '{}',
    min_severity  TEXT,
    location_mode TEXT        NOT NULL DEFAULT 'NONE',
    country_codes TEXT[]      NOT NULL DEFAULT '{}',
    region_codes  TEXT[]      NOT NULL DEFAULT '{}',
    center        geography(Point, 4326),
    radius_km     DOUBLE PRECISION,
    enabled       BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ NOT NULL,
    CONSTRAINT subscription_location_mode_check CHECK (location_mode IN ('NONE', 'AREA', 'RADIUS')),
    CONSTRAINT subscription_radius_check CHECK (
        location_mode <> 'RADIUS' OR (center IS NOT NULL AND radius_km IS NOT NULL AND radius_km > 0))
);
CREATE INDEX subscription_type_idx ON subscription (alert_type) WHERE enabled;
