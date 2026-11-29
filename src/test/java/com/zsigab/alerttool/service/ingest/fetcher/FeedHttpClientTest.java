package com.zsigab.alerttool.service.ingest.fetcher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import com.zsigab.alerttool.model.Alert;
import com.zsigab.alerttool.model.Source;
import com.zsigab.alerttool.model.SourceKind;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Tests the size limit and the charset handling of the HTTP client. A local JDK server plays the feed. */
class FeedHttpClientTest {

    private static HttpServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/big", ex -> {
            byte[] b = new byte[2000];
            java.util.Arrays.fill(b, (byte) 'a');
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        server.createContext("/latin1-decl", ex -> {
            String xml = "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?><rss version=\"2.0\"><channel>"
                + "<title>t</title><item><title>Café über</title><link>http://x/1</link></item>"
                + "</channel></rss>";
            send(ex, xml, "application/rss+xml");
        });
        server.createContext("/latin1-header", ex -> {
            String xml = "<?xml version=\"1.0\"?><rss version=\"2.0\"><channel>"
                + "<title>t</title><item><title>Café über</title><link>http://x/1</link></item>"
                + "</channel></rss>";
            send(ex, xml, "text/xml; charset=ISO-8859-1");
        });
        server.start();
    }

    private static void send(com.sun.net.httpserver.HttpExchange ex, String xml, String type) throws java.io.IOException {
        byte[] b = xml.getBytes(StandardCharsets.ISO_8859_1);
        ex.getResponseHeaders().add("Content-Type", type);
        ex.sendResponseHeaders(200, b.length);
        ex.getResponseBody().write(b);
        ex.close();
    }

    @AfterAll
    static void stopServer() {
        server.stop(0);
    }

    private static Source source(String path) {
        return new Source("NATURAL_DISASTER", SourceKind.RSS, "t",
            "http://127.0.0.1:" + server.getAddress().getPort() + path, 300);
    }

    @Test
    void bodyLargerThanLimitGivesError() {
        FeedHttpClient client = new FeedHttpClient("alert-tool/test", 1000);

        assertThatThrownBy(() -> client.get(source("/big")))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("larger than 1000");
    }

    @Test
    void bodyWithinLimitIsRead() {
        FeedHttpClient client = new FeedHttpClient("alert-tool/test", 2000);

        assertThat(client.get(source("/big")).body()).hasSize(2000);
    }

    @Test
    void readsIso88591FeedWithXmlDeclaration() {
        FeedHttpClient client = new FeedHttpClient("alert-tool/test", 10_000);
        RssFetcher fetcher = new RssFetcher(java.time.Clock.fixed(Instant.parse("2026-11-29T12:00:00Z"), java.time.ZoneOffset.UTC));

        List<Alert> alerts = fetcher.fetch(source("/latin1-decl"), client).alerts();

        assertThat(alerts).extracting(Alert::getTitle).containsExactly("Café über");
    }

    @Test
    void readsIso88591FeedWithHttpCharset() {
        FeedHttpClient client = new FeedHttpClient("alert-tool/test", 10_000);
        RssFetcher fetcher = new RssFetcher();

        List<Alert> alerts = fetcher.fetch(source("/latin1-header"), client).alerts();

        assertThat(alerts).extracting(Alert::getTitle).containsExactly("Café über");
    }
}
