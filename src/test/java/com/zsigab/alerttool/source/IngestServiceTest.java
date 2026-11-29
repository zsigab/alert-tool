package com.zsigab.alerttool.source;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zsigab.alerttool.alert.AlertBus;
import com.zsigab.alerttool.alert.AlertStore;
import com.zsigab.alerttool.alert.AlertStored;
import com.zsigab.alerttool.alert.NormalizedAlert;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.OptionalLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class IngestServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-29T12:00:00Z");

    private final SourceRepository sources = mock(SourceRepository.class);
    private final AlertStore store = mock(AlertStore.class);
    private final AlertBus bus = mock(AlertBus.class);
    private final FeedHttpClient http = mock(FeedHttpClient.class);
    private final SourceFetcher fetcher = mock(SourceFetcher.class);
    private IngestService service;

    private final Source source = new Source(7, "NEWS", SourceKind.RSS, "n", "http://x", null, true, 300,
        null, null, null, null);
    private final NormalizedAlert alert1 = alert("a1");
    private final NormalizedAlert alert2 = alert("a2");

    private static NormalizedAlert alert(String id) {
        return new NormalizedAlert(id, "t", null, null, null, NOW, null, null, List.of(), List.of());
    }

    @BeforeEach
    void setUp() {
        when(fetcher.kind()).thenReturn(SourceKind.RSS);
        service = new IngestService(sources, store, bus, http, List.of(fetcher), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void storesNewAlertsPublishesThemAndSavesStatus() {
        when(fetcher.fetch(source, http)).thenReturn(new FetchResult(false, List.of(alert1, alert2), "e1", "lm1"));
        when(store.insert(7, "NEWS", alert1, NOW)).thenReturn(OptionalLong.of(11));
        when(store.insert(7, "NEWS", alert2, NOW)).thenReturn(OptionalLong.empty());

        int created = service.poll(source);

        assertThat(created).isEqualTo(1);
        verify(bus).publish(new AlertStored(11, 7, "NEWS"));
        verify(sources).saveStatus(7, NOW, "OK: 1 new of 2", "e1", "lm1");
    }

    @Test
    void notModifiedSavesStatusAndStoresNothing() {
        when(fetcher.fetch(source, http)).thenReturn(FetchResult.unchanged());

        assertThat(service.poll(source)).isZero();

        verify(sources).saveStatus(7, NOW, "NOT_MODIFIED", null, null);
        verify(store, never()).insert(anyLong(), any(), any(), any());
    }

    @Test
    void failureSavesErrorStatusAndDoesNotThrow() {
        when(fetcher.fetch(source, http)).thenThrow(new IllegalStateException("HTTP 503"));

        assertThat(service.poll(source)).isZero();

        verify(sources).saveStatus(eq(7L), eq(NOW), eq("ERROR: HTTP 503"), isNull(), isNull());
    }

    @Test
    void sourceKindWithoutFetcherGivesErrorStatus() {
        Source nws = new Source(8, "NATURAL_DISASTER", SourceKind.NWS, "n", "http://y", null, true, 300,
            null, null, null, null);

        assertThat(service.poll(nws)).isZero();

        verify(sources).saveStatus(eq(8L), eq(NOW), eq("ERROR: No fetcher for kind NWS"), isNull(), isNull());
    }

    @Test
    void pollsOnlyDueSources() {
        Source recent = new Source(9, "NEWS", SourceKind.RSS, "r", "http://z", null, true, 300,
            NOW.minusSeconds(10), null, null, null);
        when(sources.findEnabled()).thenReturn(List.of(source, recent));
        when(fetcher.fetch(source, http)).thenReturn(new FetchResult(false, List.of(alert1), null, null));
        when(store.insert(7, "NEWS", alert1, NOW)).thenReturn(OptionalLong.of(1));

        assertThat(service.pollDueSources()).isEqualTo(1);

        verify(fetcher, never()).fetch(recent, http);
    }
}
