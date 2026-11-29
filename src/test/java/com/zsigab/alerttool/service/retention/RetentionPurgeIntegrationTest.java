package com.zsigab.alerttool.service.retention;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** Runs the purge against PostGIS. Old alerts and their deliveries go. New alerts stay. Skipped without Docker. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
class RetentionPurgeIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGIS = new PostgreSQLContainer(
        DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private RetentionService retention;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM delivery");
        jdbc.update("DELETE FROM alert");
        jdbc.update("DELETE FROM subscription_channel");
        jdbc.update("DELETE FROM channel");
        jdbc.update("DELETE FROM subscription");
        jdbc.update("INSERT INTO app_user (id, email, role, auth_provider, password_hash, created_at) "
            + "VALUES (1, 'retention@example.com', 'USER', 'LOCAL', 'x', now()) ON CONFLICT DO NOTHING");
    }

    private long alert(String externalId, int ageDays) {
        long sourceId = jdbc.queryForObject("SELECT min(id) FROM source", Long.class);
        return jdbc.queryForObject("""
            INSERT INTO alert (source_id, alert_type, external_id, title, published_at, fetched_at)
            VALUES (?, 'NEWS', ?, 't', now() - make_interval(days => ?), now() - make_interval(days => ?))
            RETURNING id""", Long.class, sourceId, externalId, ageDays, ageDays);
    }

    private void delivery(long subscriptionId, long alertId, long channelId) {
        jdbc.update("INSERT INTO delivery (subscription_id, alert_id, channel_id, status, next_attempt_at) "
            + "VALUES (?, ?, ?, 'SENT', now())", subscriptionId, alertId, channelId);
    }

    @Test
    void purgeDeletesOldAlertsWithDeliveriesAndKeepsNewOnes() {
        long sub = jdbc.queryForObject("""
            INSERT INTO subscription (user_id, name, alert_type, location_mode, enabled, created_at)
            VALUES (1, 's', 'NEWS', 'NONE', true, now()) RETURNING id""", Long.class);
        long channel = jdbc.queryForObject(
            "INSERT INTO channel (user_id, type, config_enc) VALUES (1, 'EMAIL', 'x') RETURNING id", Long.class);
        long oldAlert = alert("old", 31);
        long newAlert = alert("new", 29);
        delivery(sub, oldAlert, channel);
        delivery(sub, newAlert, channel);

        assertThat(retention.purge()).isEqualTo(1);

        assertThat(jdbc.queryForList("SELECT id FROM alert", Long.class)).containsExactly(newAlert);
        assertThat(jdbc.queryForList("SELECT alert_id FROM delivery", Long.class)).containsExactly(newAlert);
    }
}
