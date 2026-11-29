package com.zsigab.alerttool.service.notification;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.GreenMailUtil;
import com.icegreen.greenmail.util.ServerSetup;
import com.zsigab.alerttool.model.ChannelType;
import com.zsigab.alerttool.model.LocationMode;
import com.zsigab.alerttool.model.Source;
import com.zsigab.alerttool.model.Subscription;
import com.zsigab.alerttool.repository.ChannelRepository;
import com.zsigab.alerttool.repository.SourceRepository;
import com.zsigab.alerttool.repository.SubscriptionRepository;
import com.zsigab.alerttool.service.ingest.IngestService;
import jakarta.mail.internet.MimeMessage;
import java.io.IOException;
import java.net.ServerSocket;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * End-to-end: WireMock RSS feed -> ingest -> alert -> matcher -> delivery -> scheduled dispatcher
 * -> email in GreenMail. The delivery scheduler runs for real.
 */
@Testcontainers(disabledWithoutDocker = true)
// The delivery scheduler runs here. Close the context after the test, so it does not outlive the container.
@DirtiesContext
@SpringBootTest(properties = {"alerttool.notification.enabled=true", "alerttool.notification.tick=PT0.2S"})
class FeedToEmailEndToEndTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGIS = new PostgreSQLContainer(
        DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));

    @RegisterExtension
    static final WireMockExtension FEED = WireMockExtension.newInstance()
        .options(wireMockConfig().dynamicPort().http2PlainDisabled(true)).build();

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
    private SourceRepository sources;
    @Autowired
    private SubscriptionRepository subscriptions;
    @Autowired
    private ChannelRepository channels;
    @Autowired
    private ChannelService channelService;
    @Autowired
    private IngestService ingest;

    @BeforeEach
    void clean() throws Exception {
        jdbc.update("INSERT INTO app_user (id, email, role, auth_provider, password_hash, created_at) "
            + "VALUES (1, 'test-user@example.com', 'USER', 'LOCAL', 'x', now()) ON CONFLICT DO NOTHING");
        jdbc.update("DELETE FROM delivery");
        jdbc.update("DELETE FROM subscription_channel");
        jdbc.update("DELETE FROM channel");
        jdbc.update("DELETE FROM subscription");
        jdbc.update("DELETE FROM alert");
        jdbc.update("DELETE FROM source WHERE url LIKE 'http://localhost%'");
        GREENMAIL.purgeEmailFromAllMailboxes();
    }

    @Test
    void feedItemBecomesAnEmail() throws Exception {
        String pubDate = DateTimeFormatter.RFC_1123_DATE_TIME.withLocale(Locale.ENGLISH)
            .format(Instant.now().atZone(ZoneOffset.UTC));
        FEED.stubFor(get(urlEqualTo("/news.xml")).willReturn(aResponse()
            .withHeader("Content-Type", "application/rss+xml").withBody("""
                <?xml version="1.0" encoding="utf-8"?>
                <rss version="2.0"><channel><title>News</title><link>http://localhost/</link>
                <description>d</description>
                <item><title>Markets rally on rate news</title>
                <description>Stocks rose sharply today.</description>
                <link>http://localhost/story/1</link>
                <pubDate>%s</pubDate><guid isPermaLink="false">story-1</guid></item>
                </channel></rss>
                """.formatted(pubDate))));
        long sourceId = jdbc.queryForObject("""
            INSERT INTO source (alert_type, kind, name, url) VALUES ('NEWS', 'RSS', 'e2e', ?)
            RETURNING id""", Long.class, "http://localhost:" + FEED.getPort() + "/news.xml");
        Source source = sources.findById(sourceId).orElseThrow();
        long sub = subscriptions.save(new Subscription(1, "news", "NEWS", null, List.of("rally"), null,
            LocationMode.NONE, List.of(), List.of(), null, null, null, true,
            Instant.now().minusSeconds(3600))).getId();
        var channel = channelService.create(1, ChannelType.EMAIL, "e2e@example.com");
        channels.link(sub, channel.getId());

        assertThat(ingest.poll(source)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM delivery", Integer.class)).isEqualTo(1);

        assertThat(GREENMAIL.waitForIncomingEmail(10000, 1)).isTrue();
        MimeMessage[] messages = GREENMAIL.getReceivedMessages();
        assertThat(messages).hasSize(1);
        assertThat(messages[0].getAllRecipients()[0].toString()).isEqualTo("e2e@example.com");
        assertThat(messages[0].getSubject()).contains("Markets rally on rate news");
        assertThat(GreenMailUtil.getBody(messages[0])).contains("Stocks rose sharply today.")
            .contains("http://localhost/story/1");
        // The scheduler marks the delivery SENT.
        long deadline = System.currentTimeMillis() + 5000;
        String status;
        do {
            status = jdbc.queryForObject("SELECT status FROM delivery", String.class);
            if ("SENT".equals(status)) {
                break;
            }
            Thread.sleep(100);
        } while (System.currentTimeMillis() < deadline);
        assertThat(status).isEqualTo("SENT");
        assertThat(jdbc.queryForObject("SELECT attempts FROM delivery", Integer.class)).isEqualTo(1);

        // A second poll gives no second alert, delivery or email.
        assertThat(ingest.poll(source)).isZero();
        Thread.sleep(1000);
        assertThat(GREENMAIL.getReceivedMessages()).hasSize(1);
    }
}
