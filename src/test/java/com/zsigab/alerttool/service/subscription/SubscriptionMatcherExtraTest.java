package com.zsigab.alerttool.service.subscription;

import static org.assertj.core.api.Assertions.assertThat;

import com.zsigab.alerttool.model.Alert;
import com.zsigab.alerttool.model.LocationMode;
import com.zsigab.alerttool.model.Severity;
import com.zsigab.alerttool.model.Subscription;
import com.zsigab.alerttool.repository.AlertRepository;
import com.zsigab.alerttool.repository.SubscriptionRepository;
import java.time.Instant;
import java.util.List;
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

/** More matcher checks against PostGIS: source, region, keyword, radius, start time, enable, delete. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
class SubscriptionMatcherExtraTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGIS = new PostgreSQLContainer(
        DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));

    private static final Instant T0 = Instant.parse("2026-01-10T12:00:00Z");

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AlertRepository alerts;
    @Autowired
    private SubscriptionRepository repo;
    @Autowired
    private SubscriptionMatcher matcher;

    private long sourceId;

    @BeforeEach
    void clean() {
        jdbc.update("INSERT INTO app_user (id, email, role, auth_provider, password_hash, created_at) "
            + "VALUES (1, 'test-user@example.com', 'USER', 'LOCAL', 'x', now()) ON CONFLICT DO NOTHING");
        jdbc.update("DELETE FROM subscription");
        jdbc.update("DELETE FROM alert");
        sourceId = jdbc.queryForObject("SELECT id FROM source WHERE kind = 'GDACS'", Long.class);
    }

    private long alert(String ext, String title, String summary, Instant published, Double lat, Double lon,
                       List<String> countries, List<String> regions) {
        Alert alert = new Alert(ext, title, summary, "http://x", Severity.MEDIUM, published, lat, lon,
            countries, regions);
        alert.assignSource(sourceId, "NATURAL_DISASTER", published);
        return alerts.save(alert).getId();
    }

    private long sub(Long source, List<String> kw, LocationMode mode, List<String> countries, List<String> regions,
                     Double lat, Double lon, Double radius, Instant created) {
        return repo.save(new Subscription(1, "s", "NATURAL_DISASTER", source, kw, null, mode,
            countries, regions, lat, lon, radius, true, created)).getId();
    }

    private void setEnabled(long id, boolean enabled) {
        Subscription sub = repo.findById(id).orElseThrow();
        sub.setEnabled(enabled);
        repo.save(sub);
    }

    @Test
    void sourceSubscriptionMatchesOnlyItsSource() {
        long other = jdbc.queryForObject("SELECT id FROM source WHERE id <> ? LIMIT 1", Long.class, sourceId);
        long mine = sub(sourceId, List.of(), LocationMode.NONE, List.of(), List.of(), null, null, null, T0);
        sub(other, List.of(), LocationMode.NONE, List.of(), List.of(), null, null, null, T0);
        long a = alert("s1", "t", "s", T0.plusSeconds(1), null, null, List.of(), List.of());
        assertThat(matcher.findMatches(a)).extracting(Subscription::getId).containsExactly(mine);
    }

    @Test
    void regionAndKeywordMatchThroughTheDatabase() {
        long region = sub(null, List.of(), LocationMode.AREA, List.of(), List.of("us-ca"), null, null, null, T0);
        long kw = sub(null, List.of("TSUNAMI"), LocationMode.NONE, List.of(), List.of(), null, null, null, T0);
        sub(null, List.of("volcano"), LocationMode.NONE, List.of(), List.of(), null, null, null, T0);
        long a = alert("r1", "Quake", "Possible tsunami risk", T0.plusSeconds(1), null, null,
            List.of(), List.of("US-CA"));
        assertThat(matcher.findMatches(a)).extracting(Subscription::getId).containsExactly(region, kw);
    }

    @Test
    void radiusInsideMatchesAndOutsideDoesNot() {
        long in = sub(null, List.of(), LocationMode.RADIUS, List.of(), List.of(), 0.0, 0.0, 120.0, T0);
        sub(null, List.of(), LocationMode.RADIUS, List.of(), List.of(), 0.0, 0.0, 100.0, T0);
        // 1 degree of longitude at the equator is about 111.2 km.
        long a = alert("d1", "t", "s", T0.plusSeconds(1), 0.0, 1.0, List.of(), List.of());
        assertThat(matcher.findMatches(a)).extracting(Subscription::getId).containsExactly(in);
    }

    @Test
    void alertAtExactStartTimeMatchesAndEarlierDoesNot() {
        long s = sub(null, List.of(), LocationMode.NONE, List.of(), List.of(), null, null, null, T0);
        long at = alert("t1", "t", "s", T0, null, null, List.of(), List.of());
        long before = alert("t2", "t", "s", T0.minusMillis(1), null, null, List.of(), List.of());
        assertThat(matcher.findMatches(at)).extracting(Subscription::getId).containsExactly(s);
        assertThat(matcher.findMatches(before)).isEmpty();
    }

    @Test
    void disableAndDeleteStopMatching() {
        long s = sub(null, List.of(), LocationMode.NONE, List.of(), List.of(), null, null, null, T0);
        long a = alert("x1", "t", "s", T0.plusSeconds(1), null, null, List.of(), List.of());
        assertThat(matcher.findMatches(a)).hasSize(1);
        setEnabled(s, false);
        assertThat(matcher.findMatches(a)).isEmpty();
        setEnabled(s, true);
        assertThat(matcher.findMatches(a)).hasSize(1);
        repo.deleteById(s);
        assertThat(matcher.findMatches(a)).isEmpty();
        assertThat(repo.findById(s)).isEmpty();
    }
}
