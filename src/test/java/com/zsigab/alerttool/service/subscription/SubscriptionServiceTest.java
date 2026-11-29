package com.zsigab.alerttool.service.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zsigab.alerttool.model.Channel;
import com.zsigab.alerttool.model.ChannelType;
import com.zsigab.alerttool.model.LocationMode;
import com.zsigab.alerttool.model.Severity;
import com.zsigab.alerttool.model.Source;
import com.zsigab.alerttool.model.SourceKind;
import com.zsigab.alerttool.model.Subscription;
import com.zsigab.alerttool.repository.ChannelRepository;
import com.zsigab.alerttool.repository.SourceRepository;
import com.zsigab.alerttool.repository.SubscriptionRepository;
import com.zsigab.alerttool.service.ConflictException;
import com.zsigab.alerttool.service.NotFoundException;
import com.zsigab.alerttool.service.alerttype.CustomRssType;
import com.zsigab.alerttool.service.alerttype.MarketType;
import com.zsigab.alerttool.service.alerttype.NaturalDisasterType;
import com.zsigab.alerttool.service.ingest.FeedUrlValidator;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class SubscriptionServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-10T12:00:00Z");
    private static final long USER = 7;

    private final SubscriptionRepository subscriptions = mock(SubscriptionRepository.class);
    private final ChannelRepository channels = mock(ChannelRepository.class);
    private final SourceRepository sources = mock(SourceRepository.class);
    private final SubscriptionService service = new SubscriptionService(subscriptions, channels, sources,
        List.of(new NaturalDisasterType(), new MarketType(), new CustomRssType()), new FeedUrlValidator(true),
        new TransactionTemplate(mock(PlatformTransactionManager.class)), 2, 2, Clock.fixed(NOW, ZoneOffset.UTC));

    SubscriptionServiceTest() {
        Channel own = new Channel(USER, ChannelType.EMAIL, "a@example.com", true);
        ReflectionTestUtils.setField(own, "id", 3L);
        when(channels.findByUserIdOrderByIdAsc(USER)).thenReturn(List.of(own));
        when(subscriptions.save(any(Subscription.class))).thenAnswer(i -> {
            Subscription s = i.getArgument(0);
            if (s.getId() == null) {
                ReflectionTestUtils.setField(s, "id", 50L);
            }
            return s;
        });
    }

    private static SubscriptionRequest request(String type, String url, List<String> keywords, Severity severity,
                                               LocationMode mode, List<String> countries, Double lat, Double lon,
                                               Double radius, List<Long> channelIds) {
        return new SubscriptionRequest("My alert", type, url, keywords, severity, mode, countries, List.of(),
            lat, lon, radius, channelIds);
    }

    private static SubscriptionRequest simple(String type) {
        return request(type, null, List.of(), null, null, List.of(), null, null, null, List.of(3L));
    }

    @Test
    void createsADisasterSubscriptionWithFiltersAndLinksTheChannels() {
        SubscriptionView view = service.create(USER, request("NATURAL_DISASTER", null, List.of("Quake"),
            Severity.HIGH, LocationMode.RADIUS, List.of(), 47.5, 19.0, 100.0, List.of(3L)));

        assertThat(view.id()).isEqualTo(50L);
        assertThat(view.alertType()).isEqualTo("NATURAL_DISASTER");
        assertThat(view.keywords()).containsExactly("quake");
        assertThat(view.minSeverity()).isEqualTo(Severity.HIGH);
        assertThat(view.locationMode()).isEqualTo(LocationMode.RADIUS);
        assertThat(view.latitude()).isEqualTo(47.5);
        assertThat(view.createdAt()).isEqualTo(NOW);
        assertThat(view.enabled()).isTrue();
        assertThat(view.channelIds()).containsExactly(3L);
        assertThat(view.feedUrl()).isNull();
        verify(channels).link(50L, 3L);
    }

    @Test
    void rejectsAnUnknownType() {
        assertThatThrownBy(() -> service.create(USER, simple("WEATHER"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.create(USER, simple(null))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.create(USER, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsABadName() {
        SubscriptionRequest blank = new SubscriptionRequest(" ", "MARKET", null, List.of(), null, null, List.of(),
            List.of(), null, null, null, List.of(3L));
        SubscriptionRequest tooLong = new SubscriptionRequest("x".repeat(101), "MARKET", null, List.of(), null,
            null, List.of(), List.of(), null, null, null, List.of(3L));

        assertThatThrownBy(() -> service.create(USER, blank)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.create(USER, tooLong)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void typeWithoutLocationDataRejectsLocationFilters() {
        assertThatThrownBy(() -> service.create(USER, request("MARKET", null, List.of(), null, LocationMode.AREA,
            List.of("US"), null, null, null, List.of(3L)))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.create(USER, request("MARKET", null, List.of(), null, null,
            List.of("US"), null, null, null, List.of(3L)))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.create(USER, request("MARKET", null, List.of(), null, null,
            List.of(), 1.0, 2.0, null, List.of(3L)))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void typeWithoutSeverityRejectsMinSeverity() {
        assertThatThrownBy(() -> service.create(USER, request("MARKET", null, List.of(), Severity.LOW, null,
            List.of(), null, null, null, List.of(3L)))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shippedTypeRejectsAFeedUrl() {
        assertThatThrownBy(() -> service.create(USER, request("MARKET", "http://example.com/x", List.of(), null,
            null, List.of(), null, null, null, List.of(3L)))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void radiusSubscriptionNeedsACenter() {
        assertThatThrownBy(() -> service.create(USER, request("NATURAL_DISASTER", null, List.of(), null,
            LocationMode.RADIUS, List.of(), null, null, null, List.of(3L)))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void needsOwnChannels() {
        assertThatThrownBy(() -> service.create(USER, request("MARKET", null, List.of(), null, null, List.of(),
            null, null, null, List.of()))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.create(USER, request("MARKET", null, List.of(), null, null, List.of(),
            null, null, null, List.of(99L)))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.create(USER, request("MARKET", null, List.of(), null, null, List.of(),
            null, null, null, List.of(3L, 3L)))).isInstanceOf(IllegalArgumentException.class);
        verify(subscriptions, never()).save(any());
    }

    @Test
    void limitsTheNumberOfKeywords() {
        List<String> many = java.util.stream.IntStream.range(0, 21).mapToObj(i -> "k" + i).toList();

        assertThatThrownBy(() -> service.create(USER, request("MARKET", null, many, null, null, List.of(), null,
            null, null, List.of(3L)))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void limitsTheNumberOfSubscriptionsForAUser() {
        when(subscriptions.countByUserId(USER)).thenReturn(2L);

        assertThatThrownBy(() -> service.create(USER, simple("MARKET"))).isInstanceOf(ConflictException.class);
        verify(subscriptions, never()).save(any());
    }

    @Test
    void customRssMakesASourceOwnedByTheUser() {
        when(sources.findByUrlForUpdate("http://example.com/feed.xml")).thenReturn(Optional.empty());
        when(sources.saveAndFlush(any(Source.class))).thenAnswer(i -> {
            Source s = i.getArgument(0);
            ReflectionTestUtils.setField(s, "id", 21L);
            return s;
        });

        SubscriptionView view = service.create(USER, request("CUSTOM_RSS", "http://example.com/feed.xml",
            List.of("rally"), null, null, List.of(), null, null, null, List.of(3L)));

        org.mockito.ArgumentCaptor<Source> captor = org.mockito.ArgumentCaptor.forClass(Source.class);
        verify(sources).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getOwnerId()).isEqualTo(USER);
        assertThat(captor.getValue().getKind()).isEqualTo(SourceKind.RSS);
        assertThat(captor.getValue().getAlertType()).isEqualTo("CUSTOM_RSS");
        assertThat(view.feedUrl()).isEqualTo("http://example.com/feed.xml");
        ArgCheck.sourceIdOfSavedSubscription(subscriptions, 21L);
    }

    @Test
    void customRssSharesTheSourceOfTheSameUrl() {
        Source existing = new Source("CUSTOM_RSS", SourceKind.RSS, "n", "http://example.com/feed.xml", 300, 99);
        ReflectionTestUtils.setField(existing, "id", 22L);
        when(sources.findByUrlForUpdate("http://example.com/feed.xml")).thenReturn(Optional.of(existing));

        service.create(USER, request("CUSTOM_RSS", "http://example.com/feed.xml", List.of(), null, null, List.of(),
            null, null, null, List.of(3L)));

        verify(sources, never()).saveAndFlush(any());
        ArgCheck.sourceIdOfSavedSubscription(subscriptions, 22L);
    }

    @Test
    void customRssReadsTheSourceAfterARaceOnTheUniqueUrl() {
        Source winner = new Source("CUSTOM_RSS", SourceKind.RSS, "n", "http://example.com/feed.xml", 300, 99);
        ReflectionTestUtils.setField(winner, "id", 23L);
        when(sources.findByUrlForUpdate("http://example.com/feed.xml")).thenReturn(Optional.empty(), Optional.of(winner));
        when(sources.saveAndFlush(any(Source.class))).thenThrow(new DataIntegrityViolationException("x"));

        service.create(USER, request("CUSTOM_RSS", "http://example.com/feed.xml", List.of(), null, null, List.of(),
            null, null, null, List.of(3L)));

        ArgCheck.sourceIdOfSavedSubscription(subscriptions, 23L);
    }

    @Test
    void customRssRejectsTheUrlOfAShippedSource() {
        Source shipped = new Source("NEWS", SourceKind.RSS, "BBC", "http://example.com/bbc.xml", 300);
        when(sources.findByUrlForUpdate("http://example.com/bbc.xml")).thenReturn(Optional.of(shipped));

        assertThatThrownBy(() -> service.create(USER, request("CUSTOM_RSS", "http://example.com/bbc.xml",
            List.of(), null, null, List.of(), null, null, null, List.of(3L)))).isInstanceOf(ConflictException.class);
        verify(subscriptions, never()).save(any());
    }

    @Test
    void customRssNeedsAValidUrl() {
        assertThatThrownBy(() -> service.create(USER, request("CUSTOM_RSS", null, List.of(), null, null, List.of(),
            null, null, null, List.of(3L)))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.create(USER, request("CUSTOM_RSS", "file:///etc/passwd", List.of(), null,
            null, List.of(), null, null, null, List.of(3L)))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void setEnabledWorksOnlyOnOwnSubscriptions() {
        Subscription mine = new Subscription(USER, "n", "MARKET", null, List.of(), null, LocationMode.NONE,
            List.of(), List.of(), null, null, null, true, NOW);
        ReflectionTestUtils.setField(mine, "id", 5L);
        Subscription other = new Subscription(USER + 1, "n", "MARKET", null, List.of(), null, LocationMode.NONE,
            List.of(), List.of(), null, null, null, true, NOW);
        ReflectionTestUtils.setField(other, "id", 6L);
        when(subscriptions.findById(5L)).thenReturn(Optional.of(mine));
        when(subscriptions.findById(6L)).thenReturn(Optional.of(other));
        when(channels.findIdsBySubscriptionId(anyLong())).thenReturn(List.of(3L));

        SubscriptionView view = service.setEnabled(USER, 5L, false);

        assertThat(view.enabled()).isFalse();
        assertThatThrownBy(() -> service.setEnabled(USER, 6L, false)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.setEnabled(USER, 404L, false)).isInstanceOf(NotFoundException.class);
        assertThat(other.isEnabled()).isTrue();
    }

    @Test
    void deleteWorksOnlyOnOwnSubscriptions() {
        Subscription other = new Subscription(USER + 1, "n", "MARKET", null, List.of(), null, LocationMode.NONE,
            List.of(), List.of(), null, null, null, true, NOW);
        when(subscriptions.findById(6L)).thenReturn(Optional.of(other));
        Subscription mine = new Subscription(USER, "n", "MARKET", null, List.of(), null, LocationMode.NONE,
            List.of(), List.of(), null, null, null, true, NOW);
        when(subscriptions.findById(5L)).thenReturn(Optional.of(mine));

        assertThatThrownBy(() -> service.delete(USER, 6L)).isInstanceOf(NotFoundException.class);
        verify(subscriptions, never()).delete(other);
        service.delete(USER, 5L);
        verify(subscriptions).delete(mine);
    }

    private Subscription customSubscription(long sourceId) {
        Subscription s = new Subscription(USER, "n", "CUSTOM_RSS", sourceId, List.of(), null, LocationMode.NONE,
            List.of(), List.of(), null, null, null, true, NOW);
        when(subscriptions.findById(5L)).thenReturn(Optional.of(s));
        return s;
    }

    @Test
    void deleteRemovesTheSourceOfAUserIfNoSubscriptionUsesItAny() {
        Subscription mine = customSubscription(21L);
        Source source = new Source("CUSTOM_RSS", SourceKind.RSS, "n", "http://example.com/f", 300, USER);
        when(subscriptions.existsBySourceId(21L)).thenReturn(false);
        when(sources.findByIdForUpdate(21L)).thenReturn(Optional.of(source));

        service.delete(USER, 5L);

        verify(subscriptions).delete(mine);
        verify(sources).delete(source);
    }

    @Test
    void deleteKeepsTheSourceIfAnotherSubscriptionUsesIt() {
        customSubscription(21L);
        when(subscriptions.existsBySourceId(21L)).thenReturn(true);

        service.delete(USER, 5L);

        verify(sources, never()).delete(any(Source.class));
    }

    @Test
    void deleteGivesTheSourceToTheSmallestRemainingSubscriber() {
        customSubscription(21L);
        Source source = new Source("CUSTOM_RSS", SourceKind.RSS, "n", "http://example.com/f", 300, USER);
        when(sources.findByIdForUpdate(21L)).thenReturn(Optional.of(source));
        when(subscriptions.existsBySourceId(21L)).thenReturn(true);
        when(subscriptions.existsBySourceIdAndUserId(21L, USER)).thenReturn(false);
        when(subscriptions.findMinUserIdBySourceId(21L)).thenReturn(77L);

        service.delete(USER, 5L);

        verify(sources).setOwner(21L, 77L);
        verify(sources, never()).delete(any(Source.class));
    }

    @Test
    void deleteKeepsTheOwnerIfTheOwnerHasAnotherSubscriptionOnTheSource() {
        customSubscription(21L);
        Source source = new Source("CUSTOM_RSS", SourceKind.RSS, "n", "http://example.com/f", 300, USER);
        when(sources.findByIdForUpdate(21L)).thenReturn(Optional.of(source));
        when(subscriptions.existsBySourceId(21L)).thenReturn(true);
        when(subscriptions.existsBySourceIdAndUserId(21L, USER)).thenReturn(true);

        service.delete(USER, 5L);

        verify(sources, never()).setOwner(anyLong(), anyLong());
    }

    @Test
    void deleteNeverRemovesAShippedSource() {
        customSubscription(21L);
        Source shipped = new Source("NEWS", SourceKind.RSS, "BBC", "http://example.com/bbc.xml", 300);
        when(subscriptions.existsBySourceId(21L)).thenReturn(false);
        when(sources.findByIdForUpdate(21L)).thenReturn(Optional.of(shipped));

        service.delete(USER, 5L);

        verify(sources, never()).delete(any(Source.class));
    }

    @Test
    void limitsTheNumberOfSourcesOfAUser() {
        when(sources.findByUrlForUpdate("http://example.com/new.xml")).thenReturn(Optional.empty());
        when(sources.countByOwnerId(USER)).thenReturn(2L);

        assertThatThrownBy(() -> service.create(USER, request("CUSTOM_RSS", "http://example.com/new.xml",
            List.of(), null, null, List.of(), null, null, null, List.of(3L)))).isInstanceOf(ConflictException.class);
        verify(sources, never()).saveAndFlush(any());
        verify(subscriptions, never()).save(any());
    }

    @Test
    void sameUrlInOtherLetterCaseGivesTheSameSource() {
        Source existing = new Source("CUSTOM_RSS", SourceKind.RSS, "n", "https://example.com/feed", 300, 99);
        ReflectionTestUtils.setField(existing, "id", 22L);
        when(sources.findByUrlForUpdate("https://example.com/feed")).thenReturn(Optional.of(existing));

        service.create(USER, request("CUSTOM_RSS", "HTTPS://Example.COM:443/feed", List.of(), null, null, List.of(),
            null, null, null, List.of(3L)));

        verify(sources, never()).saveAndFlush(any());
        ArgCheck.sourceIdOfSavedSubscription(subscriptions, 22L);
    }

    /** A helper for the check of the saved subscription. */
    private static final class ArgCheck {
        static void sourceIdOfSavedSubscription(SubscriptionRepository repo, long expected) {
            org.mockito.ArgumentCaptor<Subscription> captor = org.mockito.ArgumentCaptor.forClass(Subscription.class);
            verify(repo).save(captor.capture());
            assertThat(captor.getValue().getSourceId()).isEqualTo(expected);
        }
    }
}
