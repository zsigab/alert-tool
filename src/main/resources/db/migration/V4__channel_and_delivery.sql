-- Channels, the link between subscriptions and channels, and deliveries (M4).
-- The table app_user comes in M5. The column channel.user_id gets its foreign key then.
-- config_enc holds the channel target (email address or Slack webhook URL), encrypted with AES-GCM.
CREATE TABLE channel (
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT  NOT NULL,
    type       TEXT    NOT NULL,
    config_enc TEXT    NOT NULL,
    enabled    BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT channel_type_check CHECK (type IN ('EMAIL', 'SLACK'))
);
CREATE INDEX channel_user_idx ON channel (user_id);

CREATE TABLE subscription_channel (
    subscription_id BIGINT NOT NULL REFERENCES subscription (id) ON DELETE CASCADE,
    channel_id      BIGINT NOT NULL REFERENCES channel (id) ON DELETE CASCADE,
    PRIMARY KEY (subscription_id, channel_id)
);

-- One row for each alert that a subscription sends to a channel. The unique key stops a second send.
CREATE TABLE delivery (
    id              BIGSERIAL PRIMARY KEY,
    subscription_id BIGINT      NOT NULL REFERENCES subscription (id) ON DELETE CASCADE,
    alert_id        BIGINT      NOT NULL REFERENCES alert (id) ON DELETE CASCADE,
    channel_id      BIGINT      NOT NULL REFERENCES channel (id) ON DELETE CASCADE,
    status          TEXT        NOT NULL DEFAULT 'PENDING',
    attempts        INTEGER     NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL,
    last_error      TEXT,
    sent_at         TIMESTAMPTZ,
    CONSTRAINT delivery_status_check CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    CONSTRAINT delivery_unique UNIQUE (subscription_id, alert_id, channel_id)
);
CREATE INDEX delivery_alert_idx ON delivery (alert_id);
CREATE INDEX delivery_channel_idx ON delivery (channel_id);
CREATE INDEX subscription_channel_channel_idx ON subscription_channel (channel_id);
CREATE INDEX delivery_due_idx ON delivery (next_attempt_at) WHERE status = 'PENDING';
CREATE INDEX delivery_failed_idx ON delivery (id) WHERE status = 'FAILED';
