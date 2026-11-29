package com.zsigab.alerttool.service.subscription;

import static org.assertj.core.api.Assertions.assertThat;

import com.zsigab.alerttool.model.Channel;
import com.zsigab.alerttool.model.ChannelType;
import com.zsigab.alerttool.model.Source;
import com.zsigab.alerttool.repository.ChannelRepository;
import com.zsigab.alerttool.repository.SourceRepository;
import java.util.List;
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
 * Checks that a custom source of a user is polled only while a subscription uses it, and that the
 * delete of a user (migration V6) leaves no source without owner. Skipped without Docker.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
class CustomSourceLifecycleDatabaseTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGIS = new PostgreSQLContainer(
        DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));

    private static final String URL = "http://93.184.216.34/feed.xml";

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private SubscriptionService service;
    @Autowired
    private SourceRepository sources;
    @Autowired
    private ChannelRepository channels;
    @Autowired
    private org.springframework.transaction.PlatformTransactionManager txManager;

    private long channelId;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM subscription");
        jdbc.update("DELETE FROM channel");
        jdbc.update("DELETE FROM source WHERE owner_id IS NOT NULL OR kind = 'RSS' AND url LIKE 'http://93.%'");
        jdbc.update("DELETE FROM app_user WHERE email LIKE 'life-%'");
        insertUser(1001, "life-a@example.com");
        insertUser(1002, "life-b@example.com");
        channelId = insertChannel(1001);
    }

    private void insertUser(long id, String email) {
        jdbc.update("INSERT INTO app_user (id, email, role, auth_provider, password_hash, created_at) "
            + "VALUES (?, ?, 'USER', 'LOCAL', 'x', now())", id, email);
    }

    private long insertChannel(long userId) {
        return channels.save(new Channel(userId, ChannelType.EMAIL, "a@example.com", true)).getId();
    }

    private SubscriptionView create(long userId, long channel, String url) {
        return service.create(userId, new SubscriptionRequest("n", "CUSTOM_RSS", url, List.of(), null, null,
            List.of(), List.of(), null, null, null, List.of(channel)));
    }

    private boolean polled(String url) {
        return sources.findPollable().stream().map(Source::getUrl).anyMatch(url::equals);
    }

    @Test
    void sourceIsDeletedAndNotPolledAfterTheLastSubscriptionGoes() {
        SubscriptionView view = create(1001, channelId, URL);
        assertThat(polled(URL)).isTrue();

        service.delete(1001, view.id());

        assertThat(polled(URL)).isFalse();
        assertThat(sources.findByUrl(URL)).isEmpty();
    }

    @Test
    void sourceStaysWhileAnotherUserUsesIt() {
        long channelB = insertChannel(1002);
        SubscriptionView a = create(1001, channelId, URL);
        create(1002, channelB, URL);

        service.delete(1001, a.id());

        assertThat(polled(URL)).isTrue();
    }

    @Test
    void sourceWithOnlyDisabledSubscriptionsIsNotPolled() {
        SubscriptionView view = create(1001, channelId, URL);

        service.setEnabled(1001, view.id(), false);

        assertThat(polled(URL)).isFalse();
        service.setEnabled(1001, view.id(), true);
        assertThat(polled(URL)).isTrue();
    }

    @Test
    void shippedSourcesArePolledWithoutSubscriptions() {
        assertThat(sources.findPollable()).hasSize(10);
    }

    @Test
    void limitsTheNumberOfSourcesOfAUser() {
        for (int i = 0; i < 10; i++) {
            create(1001, channelId, "http://93.184.216.34/f" + i);
        }

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> create(1001, channelId, "http://93.184.216.34/f10"))
            .isInstanceOf(com.zsigab.alerttool.service.ConflictException.class);
    }

    @Test
    void deletingAUserLeavesNoOrphanSource() {
        long channelB = insertChannel(1002);
        create(1001, channelId, URL);
        create(1001, channelId, "http://93.184.216.34/shared");
        create(1002, channelB, "http://93.184.216.34/shared");

        jdbc.update("DELETE FROM app_user WHERE id = 1001");

        assertThat(sources.findByUrl(URL)).isEmpty();
        Source shared = sources.findByUrl("http://93.184.216.34/shared").orElseThrow();
        assertThat(shared.getOwnerId()).isEqualTo(1002L);
    }

    @Test
    void ownerLeavingASharedSourceGivesItToTheOtherSubscriber() {
        long channelB = insertChannel(1002);
        List<SubscriptionView> mine = new java.util.ArrayList<>();
        for (int i = 0; i < 10; i++) {
            String url = "http://93.184.216.34/own" + i;
            mine.add(create(1001, channelId, url));
            create(1002, channelB, url);
        }

        for (SubscriptionView v : mine) {
            service.delete(1001, v.id());
        }

        assertThat(sources.countByOwnerId(1001L)).isZero();
        assertThat(sources.findByUrl("http://93.184.216.34/own0").orElseThrow().getOwnerId()).isEqualTo(1002L);
        // User A can make new feeds again.
        create(1001, channelId, "http://93.184.216.34/new");
    }

    @Test
    void ownerKeepsTheSourceWhileHavingAnotherSubscriptionOnIt() {
        long channelB = insertChannel(1002);
        SubscriptionView first = create(1001, channelId, URL);
        create(1001, channelId, URL);
        create(1002, channelB, URL);

        service.delete(1001, first.id());

        assertThat(sources.findByUrl(URL).orElseThrow().getOwnerId()).isEqualTo(1001L);
    }

    @Test
    void lockingQueriesRunInATransaction() {
        create(1001, channelId, URL);
        var template = new org.springframework.transaction.support.TransactionTemplate(txManager);
        Source source = template.execute(st -> sources.findByUrlForUpdate(URL).orElseThrow());
        boolean none = template.execute(st -> sources.findByUrlForUpdate("http://93.184.216.34/none").isEmpty());

        assertThat(source.getUrl()).isEqualTo(URL);
        assertThat(none).isTrue();
    }

    @Test
    void deleteWaitsForTheLockOfAParallelCreate() throws Exception {
        long channelB = insertChannel(1002);
        SubscriptionView a = create(1001, channelId, URL);
        var template = new org.springframework.transaction.support.TransactionTemplate(txManager);
        java.util.concurrent.CountDownLatch locked = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            // Transaction 1 holds the source lock and adds a subscription of user B, as a create does.
            var holder = pool.submit(() -> template.executeWithoutResult(st -> {
                sources.findByUrlForUpdate(URL).orElseThrow();
                jdbc.update("INSERT INTO subscription (user_id, name, alert_type, source_id, location_mode, "
                    + "enabled, created_at) SELECT 1002, 'b', 'CUSTOM_RSS', id, 'NONE', true, now() "
                    + "FROM source WHERE url = ?", URL);
                locked.countDown();
                try {
                    release.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
            locked.await();
            var deleter = pool.submit(() -> service.delete(1001, a.id()));
            Thread.sleep(500);
            assertThat(deleter.isDone()).as("delete waits for the lock").isFalse();
            release.countDown();
            holder.get(10, java.util.concurrent.TimeUnit.SECONDS);
            deleter.get(10, java.util.concurrent.TimeUnit.SECONDS);
        } finally {
            release.countDown();
            pool.shutdownNow();
        }

        // The subscription of user B and the source stay. B owns the source now.
        assertThat(jdbc.queryForObject("SELECT count(*) FROM subscription WHERE user_id = 1002", Integer.class))
            .isEqualTo(1);
        assertThat(sources.findByUrl(URL).orElseThrow().getOwnerId()).isEqualTo(1002L);
    }
}
