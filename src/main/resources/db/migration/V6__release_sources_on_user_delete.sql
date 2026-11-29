-- Before a user is deleted: delete the custom feeds that no other user uses, and give the
-- other feeds to a remaining subscriber. Without this, the foreign key would set owner_id to NULL.
-- A source without owner looks like a shipped source, and the poller would poll it for ever.
CREATE FUNCTION app_user_release_sources() RETURNS trigger AS $$
BEGIN
    DELETE FROM source s
     WHERE s.owner_id = OLD.id
       AND NOT EXISTS (SELECT 1 FROM subscription sub WHERE sub.source_id = s.id AND sub.user_id <> OLD.id);
    UPDATE source s
       SET owner_id = (SELECT MIN(sub.user_id) FROM subscription sub
                        WHERE sub.source_id = s.id AND sub.user_id <> OLD.id)
     WHERE s.owner_id = OLD.id;
    RETURN OLD;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER app_user_release_sources BEFORE DELETE ON app_user
    FOR EACH ROW EXECUTE FUNCTION app_user_release_sources();
