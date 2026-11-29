package com.zsigab.alerttool.service.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import com.zsigab.alerttool.model.Alert;
import com.zsigab.alerttool.model.Channel;
import com.zsigab.alerttool.model.ChannelType;
import com.zsigab.alerttool.model.Delivery;
import com.zsigab.alerttool.model.DeliveryStatus;
import com.zsigab.alerttool.model.LocationMode;
import com.zsigab.alerttool.model.Subscription;
import com.zsigab.alerttool.repository.AlertRepository;
import com.zsigab.alerttool.repository.ChannelRepository;
import com.zsigab.alerttool.repository.DeliveryRepository;
import com.zsigab.alerttool.repository.SubscriptionRepository;
import com.zsigab.alerttool.service.AlertStored;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Checks migration V4, the encrypted column, the planner and the dispatcher against PostGIS and a
 * local Slack stub. Skipped without Docker.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
class NotificationDatabaseTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGIS = new PostgreSQLContainer(
        DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));

    private static final Instant T0 = Instant.parse("2026-01-10T12:00:00Z");

    private static HttpServer slackStub;
    private static final AtomicInteger SLACK_STATUS = new AtomicInteger(200);
    private static final List<String> SLACK_BODIES = new CopyOnWriteArrayList<>();

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AlertRepository alerts;
    @Autowired
    private SubscriptionRepository subscriptions;
    @Autowired
    private ChannelRepository channels;
    @Autowired
    private DeliveryRepository deliveries;
    @Autowired
    private DeliveryPlanner planner;
    @Autowired
    private DeliveryDispatcher dispatcher;
    @Autowired
    private ApplicationEventPublisher publisher;

    /** The URL check compares the port, so the prefix holds the port of the stub. */
    @DynamicPropertySource
    static void slackPrefix(DynamicPropertyRegistry registry) {
        registry.add("alerttool.notification.slack.allowed-url-prefix",
            () -> "http://127.0.0.1:" + slackStub.getAddress().getPort() + "/");
    }

    @BeforeAll
    static void startStub() throws IOException {
        slackStub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        slackStub.createContext("/hook", exchange -> {
            SLACK_BODIES.add(new String(exchange.getRequestBody().readAllBytes()));
            exchange.sendResponseHeaders(SLACK_STATUS.get(), -1);
            exchange.close();
        });
        slackStub.start();
    }

    @AfterAll
    static void stopStub() {
        slackStub.stop(0);
    }

    @BeforeEach
    void clean() {
        jdbc.update("INSERT INTO app_user (id, email, role, auth_provider, password_hash, created_at) "
            + "VALUES (1, 'test-user@example.com', 'USER', 'LOCAL', 'x', now()) ON CONFLICT DO NOTHING");
        SLACK_STATUS.set(200);
        SLACK_BODIES.clear();
        jdbc.update("DELETE FROM delivery");
        jdbc.update("DELETE FROM subscription_channel");
        jdbc.update("DELETE FROM channel");
        jdbc.update("DELETE FROM subscription");
        jdbc.update("DELETE FROM alert");
    }

    private String hookUrl() {
        return "http://127.0.0.1:" + slackStub.getAddress().getPort() + "/hook/secret-token";
    }

    private long alert(String ext) {
        long sourceId = jdbc.queryForObject("SELECT id FROM source WHERE kind = 'GDACS'", Long.class);
        Alert alert = new Alert(ext, "Quake " + ext, "summary", "http://x", null, T0.plusSeconds(60),
            null, null, List.of(), List.of());
        alert.assignSource(sourceId, "NATURAL_DISASTER", T0);
        return alerts.save(alert).getId();
    }

    private long subscription() {
        return subscriptions.save(new Subscription(1, "all", "NATURAL_DISASTER", null, List.of(), null,
            LocationMode.NONE, List.of(), List.of(), null, null, null, true, T0)).getId();
    }

    private long channel(ChannelType type, String target, boolean enabled) {
        return channels.save(new Channel(1, type, target, enabled)).getId();
    }

    private List<Map<String, Object>> rows() {
        return jdbc.queryForList("SELECT * FROM delivery ORDER BY id");
    }

    @Test
    void channelTargetIsEncryptedInTheDatabaseAndReadBackAsPlainText() {
        long id = channel(ChannelType.SLACK, hookUrl(), true);

        String raw = jdbc.queryForObject("SELECT config_enc FROM channel WHERE id = ?", String.class, id);

        assertThat(raw).startsWith("v1:").doesNotContain("secret-token");
        Channel read = channels.findById(id).orElseThrow();
        assertThat(read.getTarget()).isEqualTo(hookUrl());
        assertThat(read.getType()).isEqualTo(ChannelType.SLACK);
        assertThat(channels.findByUserIdOrderByIdAsc(1)).hasSize(1);
    }

    @Test
    void plannerMakesDeliveriesForEnabledChannelsOnlyAndNeverTwice() {
        long sub = subscription();
        long on = channel(ChannelType.SLACK, hookUrl(), true);
        long off = channel(ChannelType.SLACK, hookUrl(), false);
        channels.link(sub, on);
        channels.link(sub, on);
        channels.link(sub, off);
        long alert = alert("e1");

        assertThat(planner.plan(alert)).isEqualTo(1);
        assertThat(planner.plan(alert)).isZero();

        assertThat(rows()).hasSize(1);
        assertThat(rows().get(0)).containsEntry("status", "PENDING").containsEntry("attempts", 0)
            .containsEntry("channel_id", on);
    }

    @Test
    void storedAlertEventPlansDeliveries() {
        long sub = subscription();
        channels.link(sub, channel(ChannelType.SLACK, hookUrl(), true));
        long alert = alert("e2");

        publisher.publishEvent(new AlertStored(alert, 1, "NATURAL_DISASTER"));

        assertThat(rows()).hasSize(1);
    }

    @Test
    void dispatcherSendsToSlackAndMarksSent() {
        long sub = subscription();
        channels.link(sub, channel(ChannelType.SLACK, hookUrl(), true));
        planner.plan(alert("e3"));

        assertThat(dispatcher.dispatchDue()).isEqualTo(1);

        assertThat(SLACK_BODIES).hasSize(1);
        assertThat(SLACK_BODIES.get(0)).contains("Quake e3");
        assertThat(rows().get(0)).containsEntry("status", "SENT").containsEntry("attempts", 1);
        assertThat(rows().get(0).get("sent_at")).isNotNull();
        assertThat(dispatcher.dispatchDue()).isZero();
    }

    @Test
    void failingSlackGivesARetryWithBackoffAndNoSecretInTheError() {
        SLACK_STATUS.set(500);
        long sub = subscription();
        channels.link(sub, channel(ChannelType.SLACK, hookUrl(), true));
        planner.plan(alert("e4"));
        Instant before = Instant.now();

        dispatcher.dispatchDue();

        Delivery d = deliveries.findAll().get(0);
        assertThat(d.getStatus()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(d.getAttempts()).isEqualTo(1);
        assertThat(d.getNextAttemptAt()).isAfterOrEqualTo(before.plusMillis(900));
        assertThat(d.getLastError()).contains("500").doesNotContain("secret-token");
        // The next try is not due yet.
        assertThat(dispatcher.dispatchDue()).isZero();
    }

    @Test
    void dueDeliveryOfAnEmailChannelFailsWithoutSmtpConfiguration() {
        long sub = subscription();
        channels.link(sub, channel(ChannelType.EMAIL, "user@example.com", true));
        planner.plan(alert("e5"));

        dispatcher.dispatchDue();

        assertThat(rows().get(0)).containsEntry("status", "FAILED");
        assertThat((String) rows().get(0).get("last_error")).contains("SMTP");
    }

    @Test
    void uniqueKeyAndStatusCheckAreInTheSchema() {
        long sub = subscription();
        long ch = channel(ChannelType.SLACK, hookUrl(), true);
        long alert = alert("e6");

        assertThat(deliveries.insertIfAbsent(sub, alert, ch, T0)).isEqualTo(1);
        assertThat(deliveries.insertIfAbsent(sub, alert, ch, T0)).isZero();
        assertThat(deliveries.findByStatusOrderByIdDesc(DeliveryStatus.FAILED,
            org.springframework.data.domain.PageRequest.of(0, 10))).isEmpty();
    }
}
