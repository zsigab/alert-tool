package com.zsigab.alerttool.service.ingest.fetcher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import com.zsigab.alerttool.model.Source;
import com.zsigab.alerttool.model.SourceKind;
import com.zsigab.alerttool.service.ingest.FeedUrlValidator;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Tests the redirect rules. The local server plays a public feed. The validator in this test
 * treats only 127.0.0.2 as private, so that the local server can be the feed.
 */
class FeedHttpClientRedirectTest {

    private static HttpServer server;
    private static int port;
    private static final AtomicInteger PRIVATE_HITS = new AtomicInteger();

    private final FeedUrlValidator validator = new FeedUrlValidator(a -> a.getHostAddress().equals("127.0.0.2"));
    private final FeedHttpClient client = new FeedHttpClient("alert-tool/test", 10_000, validator);

    @BeforeAll
    static void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        port = server.getAddress().getPort();
        server.createContext("/to-private", ex -> {
            ex.getResponseHeaders().add("Location", "http://127.0.0.2:" + port + "/secret");
            ex.sendResponseHeaders(302, -1);
            ex.close();
        });
        server.createContext("/to-feed", ex -> {
            ex.getResponseHeaders().add("Location", "/feed");
            ex.sendResponseHeaders(302, -1);
            ex.close();
        });
        server.createContext("/loop", ex -> {
            ex.getResponseHeaders().add("Location", "/loop");
            ex.sendResponseHeaders(302, -1);
            ex.close();
        });
        server.createContext("/feed", ex -> {
            byte[] b = "ok".getBytes();
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        server.createContext("/secret", ex -> {
            PRIVATE_HITS.incrementAndGet();
            ex.sendResponseHeaders(200, -1);
            ex.close();
        });
        server.start();
    }

    @AfterAll
    static void stopServer() {
        server.stop(0);
    }

    private static Source userSource(String path) {
        return new Source("CUSTOM_RSS", SourceKind.RSS, "t", "http://localhost:" + port + path, 300, 7L);
    }

    @Test
    void refusesARedirectToAPrivateAddressForAUserSource() {
        assertThatThrownBy(() -> client.get(userSource("/to-private")))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("public address");
        assertThat(PRIVATE_HITS.get()).isZero();
    }

    @Test
    void followsARelativeRedirectToAPublicAddressForAUserSource() {
        assertThat(client.get(userSource("/to-feed")).body()).isEqualTo("ok");
    }

    @Test
    void checksTheHostAgainBeforeTheFirstRequestOfAUserSource() {
        Source source = new Source("CUSTOM_RSS", SourceKind.RSS, "t", "http://127.0.0.2:" + port + "/feed", 300, 7L);

        assertThatThrownBy(() -> client.get(source)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void stopsAfterTooManyRedirects() {
        assertThatThrownBy(() -> client.get(userSource("/loop")))
            .isInstanceOf(IllegalStateException.class).hasMessageContaining("Too many redirects");
    }

    @Test
    void doesNotAutomaticallyFollowARedirect() {
        // A redirect is never followed without a check: the 302 must not reach the private path.
        assertThatThrownBy(() -> client.get(userSource("/to-private"))).isInstanceOf(RuntimeException.class);
        assertThat(PRIVATE_HITS.get()).isZero();
    }
}
