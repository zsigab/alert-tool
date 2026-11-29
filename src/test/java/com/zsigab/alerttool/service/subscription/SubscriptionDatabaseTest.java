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

/** Checks migration V3, the SQL prefilter and the matcher against PostGIS. Skipped without Docker. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
class SubscriptionDatabaseTest {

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

    private long alert(String ext, String title, Severity sev, Instant published, Double lat, Double lon,
                       List<String> countries) {
        Alert alert = new Alert(ext, title, "summary", "http://x", sev, published, lat, lon, countries, List.of());
        alert.assignSource(sourceId, "NATURAL_DISASTER", published);
        return alerts.save(alert).getId();
    }

    private long save(String name, List<String> keywords, Severity min, LocationMode mode, List<String> countries,
                      Double lat, Double lon, Double radius, boolean enabled) {
        return repo.save(new Subscription(1, name, "NATURAL_DISASTER", null, keywords, min, mode,
            countries, List.of(), lat, lon, radius, enabled, T0)).getId();
    }

    @Test
    void savedSubscriptionIsReadBackWithAllFields() {
        long id = save("all", List.of("Quake"), Severity.HIGH, LocationMode.RADIUS, List.of(),
            -33.45, -70.66, 200.0, true);

        Subscription s = repo.findById(id).orElseThrow();

        assertThat(s.getKeywords()).containsExactly("quake");
        assertThat(s.getMinSeverity()).isEqualTo(Severity.HIGH);
        assertThat(s.getLocationMode()).isEqualTo(LocationMode.RADIUS);
        assertThat(s.getCenterLatitude()).isCloseTo(-33.45, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(s.getCenterLongitude()).isCloseTo(-70.66, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(s.getRadiusKm()).isEqualTo(200.0);
        assertThat(s.getCreatedAt()).isEqualTo(T0);
        assertThat(repo.findByUserIdOrderByIdAsc(1)).hasSize(1);
    }

    @Test
    void matcherAppliesAllRulesAgainstTheDatabase() {
        long everything = save("everything", List.of(), null, LocationMode.NONE, List.of(), null, null, null, true);
        save("high", List.of(), Severity.HIGH, LocationMode.NONE, List.of(), null, null, null, true);
        long chile = save("chile", List.of(), null, LocationMode.AREA, List.of("chl"), null, null, null, true);
        long near = save("near", List.of(), null, LocationMode.RADIUS, List.of(), -33.45, -70.66, 150.0, true);
        save("word", List.of("volcano"), null, LocationMode.NONE, List.of(), null, null, null, true);
        save("off", List.of(), null, LocationMode.NONE, List.of(), null, null, null, false);

        long quake = alert("e1", "Earthquake near Valparaiso", Severity.MEDIUM, T0.plusSeconds(60),
            -33.05, -71.62, List.of("CHL"));

        assertThat(matcher.findMatches(quake)).extracting(Subscription::getId)
            .containsExactly(everything, chile, near);
    }

    @Test
    void alertBeforeSubscriptionStartDoesNotMatch() {
        save("everything", List.of(), null, LocationMode.NONE, List.of(), null, null, null, true);
        long old = alert("e2", "Old quake", Severity.HIGH, T0.minusSeconds(1), null, null, List.of());

        assertThat(matcher.findMatches(old)).isEmpty();
    }

    @Test
    void alertWithoutSeverityOrPointDoesNotMatchStrictSubscriptions() {
        save("high", List.of(), Severity.LOW, LocationMode.NONE, List.of(), null, null, null, true);
        save("near", List.of(), null, LocationMode.RADIUS, List.of(), 0.0, 0.0, 1000.0, true);
        long plain = alert("e3", "No data", null, T0.plusSeconds(5), null, null, List.of());

        assertThat(matcher.findMatches(plain)).isEmpty();
    }

    @Test
    void unknownAlertGivesNoMatch() {
        assertThat(matcher.findMatches(-1L)).isEmpty();
    }

    @Test
    void severityRulesAgreeBetweenSqlAndJava() {
        long extremeOnly = save("x", List.of(), Severity.EXTREME, LocationMode.NONE, List.of(), null, null, null, true);
        long highOnly = save("h", List.of(), Severity.HIGH, LocationMode.NONE, List.of(), null, null, null, true);
        long high = alert("e4", "High", Severity.HIGH, T0.plusSeconds(5), null, null, List.of());
        long extreme = alert("e5", "Extreme", Severity.EXTREME, T0.plusSeconds(5), null, null, List.of());

        assertThat(matcher.findMatches(high)).extracting(Subscription::getId).containsExactly(highOnly);
        assertThat(matcher.findMatches(extreme)).extracting(Subscription::getId)
            .containsExactly(extremeOnly, highOnly);
    }
}
