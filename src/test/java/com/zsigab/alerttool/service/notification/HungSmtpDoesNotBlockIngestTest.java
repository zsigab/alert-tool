package com.zsigab.alerttool.service.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.verify;

import com.zsigab.alerttool.model.ChannelType;
import com.zsigab.alerttool.model.LocationMode;
import com.zsigab.alerttool.model.Subscription;
import com.zsigab.alerttool.repository.ChannelRepository;
import com.zsigab.alerttool.repository.SubscriptionRepository;
import com.zsigab.alerttool.service.ingest.IngestService;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * A SMTP server accepts the connection and never answers. The delivery job blocks in the send.
 * The ingest job must still run, because the two jobs use two scheduler threads.
 */
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@SpringBootTest(properties = {
    "alerttool.notification.enabled=true", "alerttool.notification.tick=PT0.2S",
    "alerttool.ingest.enabled=true", "alerttool.ingest.tick=PT0.5S"})
class HungSmtpDoesNotBlockIngestTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGIS = new PostgreSQLContainer(
        DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));

    static final ServerSocket SILENT;
    static final AtomicInteger ACCEPTED = new AtomicInteger();
    static final List<Socket> OPEN = new ArrayList<>();

    static {
        try {
            SILENT = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        Thread acceptor = new Thread(() -> {
            while (!SILENT.isClosed()) {
                try {
                    Socket s = SILENT.accept();
                    synchronized (OPEN) {
                        OPEN.add(s);
                    }
                    ACCEPTED.incrementAndGet();
                } catch (IOException e) {
                    return;
                }
            }
        });
        acceptor.setDaemon(true);
        acceptor.start();
    }

    @DynamicPropertySource
    static void mail(DynamicPropertyRegistry registry) {
        registry.add("spring.mail.host", () -> "127.0.0.1");
        registry.add("spring.mail.port", SILENT::getLocalPort);
    }

    @AfterAll
    static void stop() throws IOException {
        SILENT.close();
        synchronized (OPEN) {
            for (Socket s : OPEN) {
                s.close();
            }
        }
    }

    @MockitoBean
    private IngestService ingest;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private SubscriptionRepository subscriptions;
    @Autowired
    private ChannelRepository channels;
    @Autowired
    private ChannelService channelService;

    @Test
    void ingestKeepsRunningWhileTheSendIsStuck() throws Exception {
        jdbc.update("INSERT INTO app_user (id, email, role, auth_provider, password_hash, created_at) "
            + "VALUES (1, 'test-user@example.com', 'USER', 'LOCAL', 'x', now()) ON CONFLICT DO NOTHING");
        long sourceId = jdbc.queryForObject("SELECT id FROM source LIMIT 1", Long.class);
        long alertId = jdbc.queryForObject("""
            INSERT INTO alert (source_id, alert_type, external_id, title, published_at, fetched_at)
            VALUES (?, 'NEWS', 'hung-1', 'Title', now(), now()) RETURNING id""", Long.class, sourceId);
        long sub = subscriptions.save(new Subscription(1, "s", "NEWS", null, List.of(), null,
            LocationMode.NONE, List.of(), List.of(), null, null, null, true, Instant.now())).getId();
        var channel = channelService.create(1, ChannelType.EMAIL, "hung@example.com");
        channels.link(sub, channel.getId());
        jdbc.update("INSERT INTO delivery (subscription_id, alert_id, channel_id, next_attempt_at) VALUES (?,?,?,now())",
            sub, alertId, channel.getId());

        // The delivery job starts after 5 s and connects to the silent server.
        long deadline = System.currentTimeMillis() + 9000;
        while (ACCEPTED.get() == 0 && System.currentTimeMillis() < deadline) {
            Thread.sleep(100);
        }
        assertThat(ACCEPTED.get()).as("the send job connected to the silent SMTP server").isEqualTo(1);

        // The ingest job starts after 10 s. The SMTP read time limit is 15 s, so the send is still stuck.
        Thread.sleep(7000);
        verify(ingest, atLeast(2)).pollDueSources();
        assertThat(jdbc.queryForObject("SELECT status FROM delivery", String.class)).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("SELECT attempts FROM delivery", Integer.class)).isZero();
    }
}
