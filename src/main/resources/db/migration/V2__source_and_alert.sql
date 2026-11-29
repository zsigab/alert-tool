-- Sources: where the app fetches data. One alert type can have many sources.
-- owner_id is set only for custom RSS sources. The foreign key to app_user comes with the user table.
CREATE TABLE source (
    id                    BIGSERIAL PRIMARY KEY,
    alert_type            TEXT        NOT NULL,
    kind                  TEXT        NOT NULL,
    name                  TEXT        NOT NULL,
    url                   TEXT        NOT NULL,
    config                JSONB       NOT NULL DEFAULT '{}'::jsonb,
    owner_id              BIGINT,
    enabled               BOOLEAN     NOT NULL DEFAULT TRUE,
    poll_interval_seconds INTEGER     NOT NULL DEFAULT 300,
    last_polled_at        TIMESTAMPTZ,
    last_status           TEXT,
    etag                  TEXT,
    last_modified         TEXT,
    CONSTRAINT source_url_unique UNIQUE (url)
);

-- Alerts: normalized items from all sources. An item is unique per source.
CREATE TABLE alert (
    id            BIGSERIAL PRIMARY KEY,
    source_id     BIGINT      NOT NULL REFERENCES source (id) ON DELETE CASCADE,
    alert_type    TEXT        NOT NULL,
    external_id   TEXT        NOT NULL,
    title         TEXT        NOT NULL,
    summary       TEXT,
    link          TEXT,
    severity      TEXT,
    published_at  TIMESTAMPTZ NOT NULL,
    fetched_at    TIMESTAMPTZ NOT NULL,
    location      geography(Point, 4326),
    country_codes TEXT[]      NOT NULL DEFAULT '{}',
    region_codes  TEXT[]      NOT NULL DEFAULT '{}',
    CONSTRAINT alert_source_external_unique UNIQUE (source_id, external_id)
);
CREATE INDEX alert_published_at_idx ON alert (published_at);
CREATE INDEX alert_location_idx ON alert USING GIST (location);

-- Default sources. Admins can disable them. Poll intervals are in seconds.
INSERT INTO source (alert_type, kind, name, url, poll_interval_seconds) VALUES
    ('NATURAL_DISASTER', 'GDACS', 'GDACS', 'https://www.gdacs.org/xml/rss.xml', 900),
    ('NATURAL_DISASTER', 'USGS',  'USGS earthquakes (M2.5+, past day)', 'https://earthquake.usgs.gov/earthquakes/feed/v1.0/summary/2.5_day.geojson', 300),
    ('NATURAL_DISASTER', 'NWS',   'NWS active alerts', 'https://api.weather.gov/alerts/active?status=actual&message_type=alert,update', 300),
    ('MARKET', 'RSS', 'CNBC Markets', 'https://search.cnbc.com/rs/search/combinedcms/view.xml?partnerId=wrss01&id=10000664', 300),
    ('MARKET', 'RSS', 'MarketWatch top stories', 'https://feeds.content.dowjones.io/public/rss/mw_topstories', 300),
    ('MARKET', 'RSS', 'Yahoo Finance S&P 500', 'https://feeds.finance.yahoo.com/rss/2.0/headline?s=%5EGSPC&region=US&lang=en-US', 300),
    ('NEWS', 'RSS', 'BBC World', 'https://feeds.bbci.co.uk/news/world/rss.xml', 300),
    ('NEWS', 'RSS', 'The Guardian World', 'https://www.theguardian.com/world/rss', 300),
    ('NEWS', 'RSS', 'Al Jazeera', 'https://www.aljazeera.com/xml/rss/all.xml', 300),
    ('NEWS', 'RSS', 'NPR World', 'https://feeds.npr.org/1004/rss.xml', 300);
