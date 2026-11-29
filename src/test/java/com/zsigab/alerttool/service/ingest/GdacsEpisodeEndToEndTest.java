package com.zsigab.alerttool.service.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import com.zsigab.alerttool.model.Source;
import com.zsigab.alerttool.repository.SourceRepository;
import com.zsigab.alerttool.service.ingest.fetcher.Fixtures;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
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

/**
 * End-to-end test: local HTTP server, real GDACS and NWS fetchers, real PostGIS.
 * Two GDACS polls give the same guid with a new episode. Two alerts must be stored.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
class GdacsEpisodeEndToEndTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGIS = new PostgreSQLContainer(
        DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));

    static HttpServer server;
    static final AtomicReference<String> gdacsBody = new AtomicReference<>();

    private static String gdacs(String episode, String level) {
        return """
            <?xml version="1.0" encoding="utf-8"?>
            <rss version="2.0" xmlns:gdacs="http://www.gdacs.org" xmlns:georss="http://www.georss.org/georss">
            <channel><title>GDACS</title><link>http://www.gdacs.org/</link><description>d</description>
            <item><title>%s flood in Testland</title><description>text</description>
            <link>http://www.gdacs.org/report.aspx?eventid=1</link>
            <pubDate>Sat, 28 Nov 2026 17:29:13 GMT</pubDate>
            <guid isPermaLink="false">FL100</guid>
            <gdacs:episodeid>%s</gdacs:episodeid>
            <gdacs:alertlevel>%s</gdacs:alertlevel>
            <gdacs:iso3>TST</gdacs:iso3>
            <georss:point>10.5 20.5</georss:point>
            </item></channel></rss>
            """.formatted(level, episode, level);
    }

    @BeforeAll
    static void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/gdacs", ex -> {
            byte[] b = gdacsBody.get().getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        server.createContext("/nws", ex -> {
            byte[] b = Fixtures.read("nws.json").getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        server.start();
    }

    @AfterAll
    static void stopServer() {
        server.stop(0);
    }

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private SourceRepository sources;
    @Autowired
    private IngestService ingest;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM alert");
        jdbc.update("DELETE FROM source WHERE url LIKE 'http://127.0.0.1%'");
    }

    private Source add(String kind, String path) {
        long id = jdbc.queryForObject("""
            INSERT INTO source (alert_type, kind, name, url) VALUES ('NATURAL_DISASTER', ?, 'test', ?)
            RETURNING id""", Long.class, kind, "http://127.0.0.1:" + server.getAddress().getPort() + path);
        return sources.findById(id).orElseThrow();
    }

    @Test
    void newEpisodeWithHigherSeverityGivesSecondAlert() {
        Source src = add("GDACS", "/gdacs");

        gdacsBody.set(gdacs("1", "Green"));
        assertThat(ingest.poll(src)).isEqualTo(1);
        // Same episode again: no new alert.
        assertThat(ingest.poll(src)).isZero();

        gdacsBody.set(gdacs("2", "Red"));
        assertThat(ingest.poll(src)).isEqualTo(1);

        List<String> ids = jdbc.queryForList(
            "SELECT external_id FROM alert WHERE source_id = ? ORDER BY external_id", String.class, src.getId());
        assertThat(ids).containsExactly("FL100:1", "FL100:2");
        assertThat(jdbc.queryForObject(
            "SELECT severity FROM alert WHERE external_id = 'FL100:2'", String.class)).isEqualTo("EXTREME");
        assertThat(jdbc.queryForObject(
            "SELECT severity FROM alert WHERE external_id = 'FL100:1'", String.class)).isEqualTo("LOW");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM alert WHERE source_id = ? AND location IS NOT NULL",
            Integer.class, src.getId())).isEqualTo(2);
    }

    @Test
    void nwsAlertsHaveZoneAndStateCodes() {
        Source src = add("NWS", "/nws");

        assertThat(ingest.poll(src)).isPositive();

        assertThat(jdbc.queryForObject(
            "SELECT count(*) FROM alert WHERE source_id = ? AND 'US-PZ' = ANY(region_codes) AND 'PZZ576' = ANY(region_codes)",
            Integer.class, src.getId())).isPositive();
        assertThat(jdbc.queryForObject(
            "SELECT count(*) FROM alert WHERE source_id = ? AND 'USA' = ANY(country_codes)",
            Integer.class, src.getId())).isPositive();
    }

    @Test
    void seededNwsUrlAcceptsUpdates() {
        assertThat(jdbc.queryForObject("SELECT url FROM source WHERE kind = 'NWS'", String.class))
            .contains("message_type=alert,update");
    }
}
