package com.zsigab.alerttool.service.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import com.zsigab.alerttool.model.Alert;
import com.zsigab.alerttool.model.Channel;
import com.zsigab.alerttool.model.ChannelType;
import com.zsigab.alerttool.model.Severity;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SlackWebhookSenderTest {

    private HttpServer server;
    private final AtomicInteger status = new AtomicInteger(200);
    private final AtomicReference<String> body = new AtomicReference<>();
    private final AtomicReference<String> contentType = new AtomicReference<>();
    private final AtomicReference<String> userAgent = new AtomicReference<>();
    private String base;
    private SlackWebhookSender sender;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/hook", exchange -> {
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            contentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
            userAgent.set(exchange.getRequestHeaders().getFirst("User-Agent"));
            exchange.sendResponseHeaders(status.get(), -1);
            exchange.close();
        });
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
        sender = new SlackWebhookSender(base + "/", "alert-tool/test");
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private Channel channel(String url) {
        return new Channel(1, ChannelType.SLACK, url, true);
    }

    private Alert alert() {
        return new Alert("e1", "Quake <M7> & more", "Big one", "https://example.org/q", Severity.HIGH,
            Instant.parse("2026-11-29T12:00:00Z"), null, null, List.of(), List.of());
    }

    @Test
    void postsJsonWithTheAlertText() {
        sender.send(channel(base + "/hook"), alert());

        assertThat(contentType.get()).startsWith("application/json");
        assertThat(userAgent.get()).isEqualTo("alert-tool/test");
        assertThat(body.get()).contains("\"text\"").contains("Quake &lt;M7&gt; &amp; more")
            .contains("Severity: HIGH").contains("Big one").contains("https://example.org/q");
    }

    @Test
    void serverErrorCanBeRetried() {
        status.set(503);

        assertThatThrownBy(() -> sender.send(channel(base + "/hook"), alert()))
            .isInstanceOfSatisfying(NotificationException.class, e -> {
                assertThat(e.isRetryable()).isTrue();
                assertThat(e.getMessage()).contains("503");
            });
    }

    @Test
    void rateLimitCanBeRetried() {
        status.set(429);

        assertThatThrownBy(() -> sender.send(channel(base + "/hook"), alert()))
            .isInstanceOfSatisfying(NotificationException.class, e -> assertThat(e.isRetryable()).isTrue());
    }

    @Test
    void clientErrorCannotBeRetried() {
        status.set(404);

        assertThatThrownBy(() -> sender.send(channel(base + "/hook"), alert()))
            .isInstanceOfSatisfying(NotificationException.class, e -> assertThat(e.isRetryable()).isFalse());
    }

    @Test
    void redirectIsNotFollowed() {
        status.set(302);

        assertThatThrownBy(() -> sender.send(channel(base + "/hook"), alert()))
            .isInstanceOfSatisfying(NotificationException.class, e -> assertThat(e.isRetryable()).isFalse());
    }

    @Test
    void connectionErrorCanBeRetriedAndHidesTheUrl() {
        server.stop(0);
        String url = base + "/hook/secret-token";

        assertThatThrownBy(() -> sender.send(channel(url), alert()))
            .isInstanceOfSatisfying(NotificationException.class, e -> {
                assertThat(e.isRetryable()).isTrue();
                assertThat(e.getMessage()).doesNotContain("secret-token").doesNotContain("127.0.0.1");
            });
    }

    @Test
    void urlOutsideThePrefixIsRejectedWithoutARequest() {
        assertThatThrownBy(() -> sender.send(channel("http://127.0.0.2:1/hook"), alert()))
            .isInstanceOfSatisfying(NotificationException.class, e -> assertThat(e.isRetryable()).isFalse());
        assertThat(body.get()).isNull();
    }

    @Test
    void defaultPrefixAllowsOnlySlackHttps() {
        SlackWebhookSender defaults = new SlackWebhookSender("https://hooks.slack.com/", "ua");

        assertThat(defaults.isAllowedUrl("https://hooks.slack.com/services/T/B/x")).isTrue();
        assertThat(defaults.isAllowedUrl("http://hooks.slack.com/services/T/B/x")).isFalse();
        assertThat(defaults.isAllowedUrl("https://hooks.slack.com.evil.example/x")).isFalse();
        assertThat(defaults.isAllowedUrl("https://hooks.slack.com/a b")).isFalse();
        assertThat(defaults.isAllowedUrl(null)).isFalse();
        assertThat(defaults.isAllowedUrl("https://hooks.slack.com@evil.example/")).isFalse();
        assertThat(defaults.isAllowedUrl("https://hooks.slack.com:8443/services/T/B/x")).isFalse();
        assertThat(defaults.isAllowedUrl("https://user:pw@hooks.slack.com/services/T/B/x")).isFalse();
        assertThat(defaults.isAllowedUrl("https://hooks.slack.com:443/services/T/B/x")).isTrue();
        assertThat(defaults.isAllowedUrl("https://HOOKS.slack.com/services/T/B/x")).isTrue();
        assertThat(defaults.isAllowedUrl("https://localhost/")).isFalse();
    }

    @Test
    void rejectsDotSegmentsInThePath() {
        SlackWebhookSender defaults = new SlackWebhookSender("https://hooks.slack.com/services/", "test");
        assertThat(defaults.isAllowedUrl("https://hooks.slack.com/services/T/B/x")).isTrue();
        assertThat(defaults.isAllowedUrl("https://hooks.slack.com/services/../api/x")).isFalse();
        assertThat(defaults.isAllowedUrl("https://hooks.slack.com/services/./T/x")).isFalse();
        assertThat(defaults.isAllowedUrl("https://hooks.slack.com/services/T/..")).isFalse();
        assertThat(defaults.isAllowedUrl("https://hooks.slack.com/services/%2e%2e/api/x")).isFalse();
        assertThat(defaults.isAllowedUrl("https://hooks.slack.com/services/%2E%2E/api/x")).isFalse();
        assertThat(defaults.isAllowedUrl("https://hooks.slack.com/services/.%2e/api/x")).isFalse();
        assertThat(defaults.isAllowedUrl("https://hooks.slack.com/services/%2e/x")).isFalse();
        assertThat(defaults.isAllowedUrl("https://hooks.slack.com/services/T/B/a..b")).isTrue();
    }

    @Test
    void textLeavesOutMissingParts() {
        Alert plain = new Alert("e", "Title", null, null, null, Instant.now(), null, null, null, null);

        assertThat(SlackWebhookSender.text(plain)).isEqualTo("*Title*");
    }
}
