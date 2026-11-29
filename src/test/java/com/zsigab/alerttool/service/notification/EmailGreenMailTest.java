package com.zsigab.alerttool.service.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.GreenMailUtil;
import com.icegreen.greenmail.util.ServerSetup;
import com.zsigab.alerttool.model.Alert;
import com.zsigab.alerttool.model.ChannelType;
import com.zsigab.alerttool.model.Delivery;
import com.zsigab.alerttool.model.DeliveryStatus;
import com.zsigab.alerttool.model.LocationMode;
import com.zsigab.alerttool.model.Severity;
import com.zsigab.alerttool.model.Subscription;
import com.zsigab.alerttool.repository.AlertRepository;
import com.zsigab.alerttool.repository.ChannelRepository;
import com.zsigab.alerttool.repository.DeliveryRepository;
import com.zsigab.alerttool.repository.SubscriptionRepository;
import jakarta.mail.internet.MimeMessage;
import java.io.IOException;
import java.net.ServerSocket;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** Email sender against a GreenMail SMTP server and real PostGIS. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "alerttool.notification.email.from=alerts@alert-tool.test")
class EmailGreenMailTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGIS = new PostgreSQLContainer(
        DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));

    static final GreenMail GREENMAIL;

    static {
        try (ServerSocket socket = new ServerSocket(0)) {
            GREENMAIL = new GreenMail(new ServerSetup(socket.getLocalPort(), "127.0.0.1", "smtp"));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        GREENMAIL.start();
    }

    @DynamicPropertySource
    static void mail(DynamicPropertyRegistry registry) {
        registry.add("spring.mail.host", () -> "127.0.0.1");
        registry.add("spring.mail.port", () -> GREENMAIL.getSmtp().getPort());
    }

    @AfterAll
    static void stop() {
        GREENMAIL.stop();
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
    private DeliveryDispatcher dispatcher;
    @Autowired
    private ChannelService channelService;

    @BeforeEach
    void clean() throws Exception {
        jdbc.update("INSERT INTO app_user (id, email, role, auth_provider, password_hash, created_at) "
            + "VALUES (1, 'test-user@example.com', 'USER', 'LOCAL', 'x', now()) ON CONFLICT DO NOTHING");
        jdbc.update("DELETE FROM delivery");
        jdbc.update("DELETE FROM subscription_channel");
        jdbc.update("DELETE FROM channel");
        jdbc.update("DELETE FROM subscription");
        jdbc.update("DELETE FROM alert");
        GREENMAIL.purgeEmailFromAllMailboxes();
    }

    @Test
    void emailWithTheAlertTextArrives() throws Exception {
        long sourceId = jdbc.queryForObject("SELECT id FROM source WHERE kind = 'GDACS'", Long.class);
        Instant t0 = Instant.parse("2026-01-10T12:00:00Z");
        Alert alert = new Alert("mail-1", "Red flood in Testland", "Rivers rise fast.", "http://x/flood",
            Severity.HIGH, t0.plusSeconds(60), null, null, List.of(), List.of());
        alert.assignSource(sourceId, "NATURAL_DISASTER", t0);
        long alertId = alerts.save(alert).getId();
        long sub = subscriptions.save(new Subscription(1, "all", "NATURAL_DISASTER", null, List.of(), null,
            LocationMode.NONE, List.of(), List.of(), null, null, null, true, t0)).getId();
        var channel = channelService.create(1, ChannelType.EMAIL, "reader@example.com");
        channels.link(sub, channel.getId());
        planner.plan(alertId);

        dispatcher.dispatchDue();

        assertThat(GREENMAIL.waitForIncomingEmail(5000, 1)).isTrue();
        MimeMessage[] messages = GREENMAIL.getReceivedMessages();
        assertThat(messages).hasSize(1);
        assertThat(messages[0].getAllRecipients()[0].toString()).isEqualTo("reader@example.com");
        assertThat(messages[0].getFrom()[0].toString()).isEqualTo("alerts@alert-tool.test");
        assertThat(messages[0].getSubject()).isEqualTo("[Alert] Red flood in Testland");
        String body = GreenMailUtil.getBody(messages[0]);
        assertThat(body).contains("Red flood in Testland").contains("Severity: HIGH")
            .contains("Rivers rise fast.").contains("http://x/flood");
        Delivery d = deliveries.findAll().get(0);
        assertThat(d.getStatus()).isEqualTo(DeliveryStatus.SENT);
        assertThat(d.getAttempts()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT config_enc FROM channel", String.class))
            .startsWith("v1:").doesNotContain("reader").doesNotContain("example.com");
    }
}
