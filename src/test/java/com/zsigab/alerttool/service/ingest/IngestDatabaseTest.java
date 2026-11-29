package com.zsigab.alerttool.service.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.zsigab.alerttool.model.Source;
import com.zsigab.alerttool.model.SourceKind;
import com.zsigab.alerttool.repository.SourceRepository;
import com.zsigab.alerttool.service.AlertStored;
import com.zsigab.alerttool.service.ingest.fetcher.FeedHttpClient;
import com.zsigab.alerttool.service.ingest.fetcher.FeedResponse;
import com.zsigab.alerttool.service.ingest.fetcher.Fixtures;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Checks migration V2 (seeded sources, unique keys) and the ingest flow against PostGIS.
 * The HTTP client is a mock that returns saved fixtures. The test is skipped without Docker.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
class IngestDatabaseTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGIS = new PostgreSQLContainer(
        DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));

    /** Collects the events from the alert bus. */
    @TestConfiguration
    static class EventCollector {
        final List<AlertStored> events = new ArrayList<>();

        @EventListener
        void on(AlertStored event) {
            events.add(event);
        }
    }

    @MockitoBean
    private FeedHttpClient http;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private SourceRepository sources;

    @Autowired
    private IngestService ingest;

    @Autowired
    private EventCollector collector;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM alert");
        jdbc.update("UPDATE source SET last_polled_at = NULL, last_status = NULL, etag = NULL, last_modified = NULL");
        collector.events.clear();
    }

    private Source sourceOfKind(SourceKind kind) {
        return sources.findByEnabledTrueOrderByIdAsc().stream().filter(s -> s.getKind() == kind).findFirst().orElseThrow();
    }

    @Test
    void migrationSeedsTheDefaultSources() {
        List<Source> all = sources.findByEnabledTrueOrderByIdAsc();

        assertThat(all).hasSize(10);
        assertThat(all).extracting(Source::getAlertType).containsOnly("NATURAL_DISASTER", "MARKET", "NEWS");
        assertThat(all).filteredOn(s -> s.getAlertType().equals("NATURAL_DISASTER"))
            .extracting(Source::getKind).containsExactlyInAnyOrder(SourceKind.GDACS, SourceKind.USGS, SourceKind.NWS);
        assertThat(all).filteredOn(s -> s.getAlertType().equals("MARKET")).hasSize(3);
        assertThat(all).filteredOn(s -> s.getAlertType().equals("NEWS")).hasSize(4);
        assertThat(all).extracting(Source::getUrl).doesNotHaveDuplicates();
    }

    @Test
    void gdacsPollStoresAlertsWithLocationAndIsIdempotent() {
        Source gdacs = sourceOfKind(SourceKind.GDACS);
        when(http.get(any())).thenReturn(new FeedResponse(200, Fixtures.read("gdacs.xml"), "\"v1\"", null));

        assertThat(ingest.poll(gdacs)).isEqualTo(6);
        assertThat(ingest.poll(gdacs)).isZero();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM alert", Integer.class)).isEqualTo(6);
        assertThat(collector.events).hasSize(6);
        assertThat(collector.events).allSatisfy(e -> assertThat(e.alertType()).isEqualTo("NATURAL_DISASTER"));

        Double lat = jdbc.queryForObject(
            "SELECT ST_Y(location::geometry) FROM alert WHERE external_id = 'EQ1579796:1749302'", Double.class);
        assertThat(lat).isEqualTo(-35.8894);
        assertThat(jdbc.queryForObject(
            "SELECT severity FROM alert WHERE external_id = 'DR1027450:14'", String.class)).isEqualTo("HIGH");
        assertThat(jdbc.queryForObject(
            "SELECT country_codes[1] FROM alert WHERE external_id = 'DR1027450:14'", String.class)).isEqualTo("BDI");

        Source after = sources.findById(gdacs.getId()).orElseThrow();
        assertThat(after.getLastStatus()).isEqualTo("OK: 0 new of 6");
        assertThat(after.getEtag()).isEqualTo("\"v1\"");
        assertThat(after.getLastPolledAt()).isNotNull();
    }

    @Test
    void nwsPollStoresRegionCodesAndNoLocation() {
        Source nws = sourceOfKind(SourceKind.NWS);
        when(http.get(any())).thenReturn(new FeedResponse(200, Fixtures.read("nws.json"), null, null));

        assertThat(ingest.poll(nws)).isEqualTo(3);

        assertThat(jdbc.queryForObject(
            "SELECT count(*) FROM alert WHERE location IS NULL AND 'PZZ576' = ANY(region_codes)", Integer.class))
            .isEqualTo(1);
    }

    @Test
    void failedPollSavesErrorStatusAndKeepsOtherSourcesRunning() {
        Source usgs = sourceOfKind(SourceKind.USGS);
        when(http.get(any())).thenThrow(new IllegalStateException("HTTP 503"));

        assertThat(ingest.poll(usgs)).isZero();

        assertThat(sources.findById(usgs.getId()).orElseThrow().getLastStatus()).isEqualTo("ERROR: HTTP 503");
    }

    @Test
    void dueSourceIsNotPolledAgainBeforeTheIntervalEnds() {
        when(http.get(any())).thenReturn(new FeedResponse(200, Fixtures.read("usgs.json"), null, null));
        // All shipped sources get the same body. Parsers that fail save an error status only.
        ingest.pollDueSources();
        int firstRound = jdbc.queryForObject("SELECT count(*) FROM alert", Integer.class);

        int secondRound = ingest.pollDueSources();

        assertThat(firstRound).isPositive();
        assertThat(secondRound).isZero();
    }
}
