package com.zsigab.alerttool.service.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import com.zsigab.alerttool.model.Source;
import com.zsigab.alerttool.repository.SourceRepository;
import com.zsigab.alerttool.service.ingest.fetcher.Fixtures;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Integration test: real HTTP client, real fetchers, real PostGIS. A local HTTP server
 * (JDK built-in) plays the feeds. WireMock is not in the pom, so the JDK server is used.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
class IngestHttpIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGIS = new PostgreSQLContainer(
        DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));

    static HttpServer server;
    static final List<String> userAgents = new CopyOnWriteArrayList<>();
    static final List<String> ifNoneMatch = new CopyOnWriteArrayList<>();
    static final AtomicInteger hits = new AtomicInteger();

    @BeforeAll
    static void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/usgs", ex -> {
            hits.incrementAndGet();
            userAgents.add(String.valueOf(ex.getRequestHeaders().getFirst("User-Agent")));
            String inm = ex.getRequestHeaders().getFirst("If-None-Match");
            ifNoneMatch.add(String.valueOf(inm));
            if ("\"e1\"".equals(inm)) {
                ex.sendResponseHeaders(304, -1);
            } else {
                byte[] b = Fixtures.read("usgs.json").getBytes(StandardCharsets.UTF_8);
                ex.getResponseHeaders().add("ETag", "\"e1\"");
                ex.sendResponseHeaders(200, b.length);
                ex.getResponseBody().write(b);
            }
            ex.close();
        });
        server.createContext("/rss", ex -> {
            byte[] b = Fixtures.read("bbc.xml").getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        server.createContext("/boom", ex -> {
            ex.sendResponseHeaders(503, -1);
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
        userAgents.clear();
        ifNoneMatch.clear();
    }

    private Source add(String kind, String path) {
        long id = jdbc.queryForObject("""
            INSERT INTO source (alert_type, kind, name, url) VALUES ('NATURAL_DISASTER', ?, 'test', ?)
            RETURNING id""", Long.class, kind, "http://127.0.0.1:" + server.getAddress().getPort() + path);
        return sources.findById(id).orElseThrow();
    }

    @Test
    void usgsPollSendsGenericUserAgentStoresAlertsAndUsesEtag() {
        Source usgs = add("USGS", "/usgs");

        int created = ingest.poll(usgs);

        assertThat(created).isPositive();
        assertThat(userAgents).hasSize(1);
        assertThat(userAgents.get(0)).startsWith("alert-tool/").doesNotContain(System.getProperty("user.name"), "@");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM alert WHERE source_id = ?", Integer.class, usgs.getId()))
            .isEqualTo(created);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM alert WHERE source_id = ? AND location IS NOT NULL",
            Integer.class, usgs.getId())).isEqualTo(created);

        Source saved = sources.findById(usgs.getId()).orElseThrow();
        assertThat(saved.getEtag()).isEqualTo("\"e1\"");

        assertThat(ingest.poll(saved)).isZero();
        assertThat(ifNoneMatch.get(1)).isEqualTo("\"e1\"");
        assertThat(sources.findById(usgs.getId()).orElseThrow().getLastStatus()).isEqualTo("NOT_MODIFIED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM alert WHERE source_id = ?", Integer.class, usgs.getId()))
            .isEqualTo(created);
    }

    @Test
    void rssPollStoresAlertsWithoutDuplicates() {
        Source rss = add("RSS", "/rss");

        int created = ingest.poll(rss);

        assertThat(created).isPositive();
        assertThat(ingest.poll(rss)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM alert WHERE source_id = ?", Integer.class, rss.getId()))
            .isEqualTo(created);
    }

    @Test
    void http503GivesErrorStatusAndNoAlerts() {
        Source bad = add("RSS", "/boom");

        assertThat(ingest.poll(bad)).isZero();

        assertThat(sources.findById(bad.getId()).orElseThrow().getLastStatus()).startsWith("ERROR").contains("503");
    }

    @Test
    void sameUrlCannotBeAddedTwice() {
        add("RSS", "/rss");
        assertThatThrownBy(() -> add("RSS", "/rss")).isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void alertsAreUniquePerSourceAndExternalId() {
        Source rss = add("RSS", "/rss");
        ingest.poll(rss);
        assertThatThrownBy(() -> jdbc.update("""
            INSERT INTO alert (source_id, alert_type, external_id, title, published_at, fetched_at)
            SELECT source_id, alert_type, external_id, title, published_at, fetched_at FROM alert LIMIT 1"""))
            .isInstanceOf(DuplicateKeyException.class);
    }
}
