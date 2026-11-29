package com.zsigab.alerttool.service.notification;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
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
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Slack webhook against WireMock and real PostGIS: success, 5xx retry with backoff, 4xx permanent
 * failure, the retry limit, and no secret URL in the error text or the logs.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
class SlackWireMockTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGIS = new PostgreSQLContainer(
        DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));

    @RegisterExtension
    static final WireMockExtension SLACK = WireMockExtension.newInstance()
        .options(wireMockConfig().dynamicPort().http2PlainDisabled(true)).build();

    /** The URL check compares the port, so the prefix holds the port of WireMock. */
    @DynamicPropertySource
    static void slackPrefix(DynamicPropertyRegistry registry) {
        registry.add("alerttool.notification.slack.allowed-url-prefix", () -> "http://localhost:" + SLACK.getPort() + "/");
    }

    private static final String SECRET = "T000/B000/SECRETTOKEN123";
    private static final String HOOK = "/services/" + SECRET;

    /** A clock that the test moves by hand. */
    static final class TestClock extends Clock {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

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
    private List<NotificationSender> senders;
    @Autowired
    private ChannelService channelService;
    @Autowired
    private BackoffPolicy defaultPolicy;

    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private TestClock clock;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT INTO app_user (id, email, role, auth_provider, password_hash, created_at) "
            + "VALUES (1, 'test-user@example.com', 'USER', 'LOCAL', 'x', now()) ON CONFLICT DO NOTHING");
        jdbc.update("DELETE FROM delivery");
        jdbc.update("DELETE FROM subscription_channel");
        jdbc.update("DELETE FROM channel");
        jdbc.update("DELETE FROM subscription");
        jdbc.update("DELETE FROM alert");
        logs.start();
        ((Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME)).addAppender(logs);
        clock = new TestClock();
    }

    @AfterEach
    void tearDown() {
        ((Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME)).detachAppender(logs);
        logs.stop();
    }

    private DeliveryDispatcher dispatcher(int maxAttempts) {
        return new DeliveryDispatcher(deliveries, channels, alerts,
            new BackoffPolicy(Duration.ofSeconds(1), maxAttempts), senders, 50, clock);
    }

    private String hookUrl() {
        return "http://localhost:" + SLACK.getPort() + HOOK;
    }

    /** One alert, one subscription, one Slack channel, one PENDING delivery that is due now. */
    private long prepare(String url) {
        long sourceId = jdbc.queryForObject("SELECT id FROM source WHERE kind = 'GDACS'", Long.class);
        Instant t0 = Instant.parse("2026-01-10T12:00:00Z");
        Alert alert = new Alert("ext-1", "Quake & <flood>", "Big summary", "http://x/1", null,
            t0.plusSeconds(60), null, null, List.of(), List.of());
        alert.assignSource(sourceId, "NATURAL_DISASTER", t0);
        long alertId = alerts.save(alert).getId();
        long sub = subscriptions.save(new Subscription(1, "all", "NATURAL_DISASTER", null, List.of(), null,
            LocationMode.NONE, List.of(), List.of(), null, null, null, true, t0)).getId();
        long ch = channels.save(new Channel(1, ChannelType.SLACK, url, true)).getId();
        channels.link(sub, ch);
        assertThat(planner.plan(alertId)).isEqualTo(1);
        // The planner used the real time. Move the test clock after it.
        clock.now = Instant.now().plusSeconds(1).truncatedTo(ChronoUnit.MILLIS);
        return deliveries.findAll().get(0).getId();
    }

    private Delivery delivery() {
        return deliveries.findAll().get(0);
    }

    private void assertNoSecret(String text) {
        assertThat(text).isNotNull().doesNotContain("SECRETTOKEN123").doesNotContain(SECRET);
    }

    private void assertNoSecretInLogs() {
        for (ILoggingEvent e : logs.list) {
            assertNoSecret(e.getFormattedMessage());
            IThrowableProxy t = e.getThrowableProxy();
            if (t != null) {
                assertNoSecret(ThrowableProxyUtil.asString(t));
            }
        }
    }

    @Test
    void successPostsJsonTextAndMarksSent() {
        SLACK.stubFor(post(urlEqualTo(HOOK)).willReturn(aResponse().withStatus(200).withBody("ok")));
        prepare(hookUrl());

        assertThat(dispatcher(5).dispatchDue()).isEqualTo(1);

        SLACK.verify(1, postRequestedFor(urlEqualTo(HOOK))
            .withHeader("Content-Type", com.github.tomakehurst.wiremock.client.WireMock.containing("application/json"))
            .withRequestBody(equalToJson("{\"text\":\"*Quake &amp; &lt;flood&gt;*\\nBig summary\\nhttp://x/1\"}")));
        Delivery d = delivery();
        assertThat(d.getStatus()).isEqualTo(DeliveryStatus.SENT);
        assertThat(d.getAttempts()).isEqualTo(1);
        assertThat(d.getSentAt()).isNotNull();
        assertThat(d.getLastError()).isNull();
        assertThat(dispatcher(5).dispatchDue()).isZero();
        SLACK.verify(1, postRequestedFor(urlEqualTo(HOOK)));
    }

    @Test
    void serverErrorRetriesWithExplicitMaximumOfFiveTriesAndFailsAfterTheFifth() {
        SLACK.stubFor(post(urlEqualTo(HOOK)).willReturn(aResponse().withStatus(503)));
        prepare(hookUrl());
        DeliveryDispatcher dispatcher = dispatcher(5);
        long[] expectedWait = {1, 2, 4, 8};

        for (int i = 0; i < 4; i++) {
            Instant before = clock.instant();
            assertThat(dispatcher.dispatchDue()).as("try %d", i + 1).isEqualTo(1);
            Delivery d = delivery();
            assertThat(d.getStatus()).isEqualTo(DeliveryStatus.PENDING);
            assertThat(d.getAttempts()).isEqualTo(i + 1);
            assertThat(Duration.between(before, d.getNextAttemptAt()).toMillis())
                .as("wait after try %d", i + 1).isEqualTo(expectedWait[i] * 1000);
            assertThat(d.getLastError()).contains("503");
            assertNoSecret(d.getLastError());
            // Not due before the wait ends.
            clock.now = d.getNextAttemptAt().minusMillis(1);
            assertThat(dispatcher.dispatchDue()).as("not due yet").isZero();
            clock.now = d.getNextAttemptAt();
        }

        assertThat(dispatcher.dispatchDue()).isEqualTo(1);
        Delivery d = delivery();
        assertThat(d.getStatus()).isEqualTo(DeliveryStatus.FAILED);
        assertThat(d.getAttempts()).isEqualTo(5);
        assertThat(d.getLastError()).contains("503");
        assertNoSecret(d.getLastError());
        // No sixth try, even later.
        clock.now = clock.now.plus(Duration.ofHours(1));
        assertThat(dispatcher.dispatchDue()).isZero();
        SLACK.verify(5, postRequestedFor(urlEqualTo(HOOK)));
        assertNoSecretInLogs();
    }

    @Test
    void effectiveBackoffPolicyBeanHasSixTriesAndWaits1_2_4_8_16() {
        assertThat(defaultPolicy.maxAttempts()).isEqualTo(6);
        long[] waits = {1, 2, 4, 8, 16};
        for (int i = 0; i < waits.length; i++) {
            assertThat(defaultPolicy.delayAfter(i + 1)).isEqualTo(Duration.ofSeconds(waits[i]));
        }
        assertThat(defaultPolicy.isExhausted(5)).isFalse();
        assertThat(defaultPolicy.isExhausted(6)).isTrue();
    }

    @Test
    void defaultPolicySendsSixRequestsAndFailsAfterTheSixth() {
        SLACK.stubFor(post(urlEqualTo(HOOK)).willReturn(aResponse().withStatus(503)));
        prepare(hookUrl());
        DeliveryDispatcher dispatcher = new DeliveryDispatcher(deliveries, channels, alerts, defaultPolicy,
            senders, 50, clock);
        long[] expectedWait = {1, 2, 4, 8, 16};

        for (int i = 0; i < 5; i++) {
            Instant before = clock.instant();
            assertThat(dispatcher.dispatchDue()).as("try %d", i + 1).isEqualTo(1);
            Delivery d = delivery();
            assertThat(d.getStatus()).isEqualTo(DeliveryStatus.PENDING);
            assertThat(d.getAttempts()).isEqualTo(i + 1);
            assertThat(Duration.between(before, d.getNextAttemptAt()).toMillis())
                .as("wait after try %d", i + 1).isEqualTo(expectedWait[i] * 1000);
            clock.now = d.getNextAttemptAt();
        }

        assertThat(dispatcher.dispatchDue()).isEqualTo(1);
        Delivery d = delivery();
        assertThat(d.getStatus()).isEqualTo(DeliveryStatus.FAILED);
        assertThat(d.getAttempts()).isEqualTo(6);
        assertThat(d.getLastError()).contains("503");
        clock.now = clock.now.plus(Duration.ofHours(1));
        assertThat(dispatcher.dispatchDue()).isZero();
        SLACK.verify(6, postRequestedFor(urlEqualTo(HOOK)));
    }

    @Test
    void dotSegmentUrlsAreRejectedByTheChannelService() {
        String base = "http://localhost:" + SLACK.getPort();
        for (String path : new String[] {"/../api/x", "/services/../api/x", "/services/%2e%2e/api/x",
            "/services/%2E%2E/api/x", "/services/.%2e/api/x", "/services/./x", "/services/%2e/x"}) {
            org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> channelService.create(1, ChannelType.SLACK, base + path))
                .as(path).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void maxAttemptsIsConfigurable() {
        SLACK.stubFor(post(urlEqualTo(HOOK)).willReturn(aResponse().withStatus(500)));
        prepare(hookUrl());
        DeliveryDispatcher dispatcher = dispatcher(2);

        dispatcher.dispatchDue();
        clock.now = delivery().getNextAttemptAt();
        dispatcher.dispatchDue();

        assertThat(delivery().getStatus()).isEqualTo(DeliveryStatus.FAILED);
        assertThat(delivery().getAttempts()).isEqualTo(2);
        SLACK.verify(2, postRequestedFor(urlEqualTo(HOOK)));
    }

    @Test
    void serverErrorThenSuccessMarksSentAfterTwoTries() {
        SLACK.stubFor(post(urlEqualTo(HOOK)).inScenario("flaky").whenScenarioStateIs("Started")
            .willReturn(aResponse().withStatus(502)).willSetStateTo("second"));
        SLACK.stubFor(post(urlEqualTo(HOOK)).inScenario("flaky").whenScenarioStateIs("second")
            .willReturn(aResponse().withStatus(200)));
        prepare(hookUrl());
        DeliveryDispatcher dispatcher = dispatcher(5);

        dispatcher.dispatchDue();
        assertThat(delivery().getStatus()).isEqualTo(DeliveryStatus.PENDING);
        clock.now = delivery().getNextAttemptAt();
        dispatcher.dispatchDue();

        assertThat(delivery().getStatus()).isEqualTo(DeliveryStatus.SENT);
        assertThat(delivery().getAttempts()).isEqualTo(2);
        SLACK.verify(2, postRequestedFor(urlEqualTo(HOOK)));
    }

    @Test
    void clientErrorFailsAtOnceWithoutRetry() {
        SLACK.stubFor(post(urlEqualTo(HOOK)).willReturn(aResponse().withStatus(404).withBody("no_service")));
        prepare(hookUrl());

        dispatcher(5).dispatchDue();

        Delivery d = delivery();
        assertThat(d.getStatus()).isEqualTo(DeliveryStatus.FAILED);
        assertThat(d.getAttempts()).isEqualTo(1);
        assertThat(d.getLastError()).contains("404");
        assertNoSecret(d.getLastError());
        clock.now = clock.now.plus(Duration.ofHours(1));
        assertThat(dispatcher(5).dispatchDue()).isZero();
        SLACK.verify(1, postRequestedFor(urlEqualTo(HOOK)));
        assertNoSecretInLogs();
    }

    @Test
    void tooManyRequestsIsRetried() {
        SLACK.stubFor(post(urlEqualTo(HOOK)).willReturn(aResponse().withStatus(429)));
        prepare(hookUrl());

        dispatcher(5).dispatchDue();

        assertThat(delivery().getStatus()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(delivery().getAttempts()).isEqualTo(1);
    }

    @Test
    void redirectIsNotFollowed() {
        SLACK.stubFor(post(urlEqualTo(HOOK)).willReturn(aResponse().withStatus(302)
            .withHeader("Location", "http://localhost:" + SLACK.getPort() + "/elsewhere")));
        SLACK.stubFor(post(urlEqualTo("/elsewhere")).willReturn(aResponse().withStatus(200)));
        prepare(hookUrl());

        dispatcher(5).dispatchDue();

        SLACK.verify(0, postRequestedFor(urlEqualTo("/elsewhere")));
        assertThat(delivery().getStatus()).isEqualTo(DeliveryStatus.FAILED);
    }

    @Test
    void connectionFaultIsRetriedAndErrorTextAndLogsHaveNoSecret() {
        SLACK.stubFor(post(urlEqualTo(HOOK)).willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));
        prepare(hookUrl());

        dispatcher(5).dispatchDue();

        Delivery d = delivery();
        assertThat(d.getStatus()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(d.getAttempts()).isEqualTo(1);
        assertNoSecret(d.getLastError());
        assertNoSecretInLogs();
    }

    @Test
    void connectionRefusedKeepsTheSecretOutOfTheErrorAndTheLogs() {
        // Port 1 has no listener. The URL check compares the port, so this sender allows port 1.
        prepare("http://localhost:1/services/" + SECRET);
        DeliveryDispatcher refused = new DeliveryDispatcher(deliveries, channels, alerts,
            new BackoffPolicy(Duration.ofSeconds(1), 5),
            List.of(new SlackWebhookSender("http://localhost:1/", "ua")), 50, clock);

        refused.dispatchDue();

        Delivery d = delivery();
        assertThat(d.getStatus()).isEqualTo(DeliveryStatus.PENDING);
        assertNoSecret(d.getLastError());
        assertNoSecretInLogs();
    }

    @Test
    void disallowedUrlIsRejectedByTheChannelService() {
        org.assertj.core.api.Assertions.assertThatThrownBy(
            () -> channelService.create(1, ChannelType.SLACK, "http://evil.example/hook"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void slackUrlAndEmailAreEncryptedInTheDatabase() {
        Channel slack = channelService.create(1, ChannelType.SLACK, hookUrl());
        Channel mail = channelService.create(1, ChannelType.EMAIL, "someone.private@example.com");

        String rawSlack = jdbc.queryForObject("SELECT config_enc FROM channel WHERE id = ?", String.class,
            slack.getId());
        String rawMail = jdbc.queryForObject("SELECT config_enc FROM channel WHERE id = ?", String.class,
            mail.getId());

        assertThat(rawSlack).startsWith("v1:").doesNotContain("SECRETTOKEN123").doesNotContain("localhost");
        assertThat(rawMail).startsWith("v1:").doesNotContain("someone").doesNotContain("example.com");
        assertThat(channels.findById(slack.getId()).orElseThrow().getTarget()).isEqualTo(hookUrl());
        assertThat(channels.findById(mail.getId()).orElseThrow().getTarget()).isEqualTo("someone.private@example.com");
        assertThat(slack.toString()).doesNotContain("SECRETTOKEN123");
        // The whole table text has no clear secret.
        String dump = jdbc.queryForList("SELECT * FROM channel").toString();
        assertThat(dump).doesNotContain("SECRETTOKEN123").doesNotContain("someone");
    }
}
