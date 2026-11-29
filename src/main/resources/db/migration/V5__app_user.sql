-- Users (M5). password_hash is null for users who log in with an external provider.
-- The email is saved in lower case. The unique key on the provider and the subject stops a second
-- account for the same external identity.
CREATE TABLE app_user (
    id               BIGSERIAL PRIMARY KEY,
    email            TEXT        NOT NULL,
    password_hash    TEXT,
    role             TEXT        NOT NULL DEFAULT 'USER',
    auth_provider    TEXT        NOT NULL DEFAULT 'LOCAL',
    provider_subject TEXT,
    created_at       TIMESTAMPTZ NOT NULL,
    CONSTRAINT app_user_email_unique UNIQUE (email),
    CONSTRAINT app_user_role_check CHECK (role IN ('USER', 'ADMIN')),
    CONSTRAINT app_user_provider_check CHECK (auth_provider IN ('LOCAL', 'GOOGLE', 'GITHUB', 'FACEBOOK')),
    CONSTRAINT app_user_local_password_check CHECK (auth_provider <> 'LOCAL' OR password_hash IS NOT NULL)
);
CREATE UNIQUE INDEX app_user_provider_subject_idx ON app_user (auth_provider, provider_subject)
    WHERE provider_subject IS NOT NULL;

-- The tables from M2 to M4 get their foreign keys to app_user.
ALTER TABLE source ADD CONSTRAINT source_owner_fk FOREIGN KEY (owner_id) REFERENCES app_user (id) ON DELETE SET NULL;
ALTER TABLE subscription ADD CONSTRAINT subscription_user_fk FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE;
ALTER TABLE channel ADD CONSTRAINT channel_user_fk FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE;
CREATE INDEX subscription_user_idx ON subscription (user_id);
