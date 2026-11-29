package com.zsigab.alerttool.service.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zsigab.alerttool.model.Alert;
import com.zsigab.alerttool.model.Source;
import com.zsigab.alerttool.model.SourceKind;
import com.zsigab.alerttool.repository.AlertRepository;
import com.zsigab.alerttool.repository.SourceRepository;
import com.zsigab.alerttool.service.AlertBus;
import com.zsigab.alerttool.service.AlertStored;
import com.zsigab.alerttool.service.ingest.fetcher.FeedHttpClient;
import com.zsigab.alerttool.service.ingest.fetcher.FetchResult;
import com.zsigab.alerttool.service.ingest.fetcher.SourceFetcher;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class IngestServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-29T12:00:00Z");

    private final SourceRepository sources = mock(SourceRepository.class);
    private final AlertRepository alerts = mock(AlertRepository.class);
    private final AlertBus bus = mock(AlertBus.class);
    private final FeedHttpClient http = mock(FeedHttpClient.class);
    private final SourceFetcher fetcher = mock(SourceFetcher.class);
    private IngestService service;

    private final Source source = source(7, "NEWS", SourceKind.RSS, null);
    private final Alert alert1 = alert("a1");
    private final Alert alert2 = alert("a2");

    private static Source source(long id, String alertType, SourceKind kind, Instant lastPolledAt) {
        Source source = new Source(alertType, kind, "n", "http://x/" + id, 300);
        ReflectionTestUtils.setField(source, "id", id);
        source.setLastPolledAt(lastPolledAt);
        return source;
    }

    private static Alert alert(String id) {
        return new Alert(id, "t", null, null, null, NOW, null, null, List.of(), List.of());
    }

    @BeforeEach
    void setUp() {
        when(fetcher.kind()).thenReturn(SourceKind.RSS);
        // The repository gives the saved alert an ID, as the database does.
        when(alerts.save(any())).thenAnswer(inv -> {
            Alert a = inv.getArgument(0);
            ReflectionTestUtils.setField(a, "id", 11L);
            return a;
        });
        service = new IngestService(sources, alerts, bus, http, List.of(fetcher), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void storesNewAlertsPublishesThemAndSavesStatus() {
        when(fetcher.fetch(source, http)).thenReturn(new FetchResult(false, List.of(alert1, alert2), "e1", "lm1"));
        when(alerts.existsBySourceIdAndExternalId(7, "a1")).thenReturn(false);
        when(alerts.existsBySourceIdAndExternalId(7, "a2")).thenReturn(true);

        int created = service.poll(source);

        assertThat(created).isEqualTo(1);
        verify(alerts).save(alert1);
        verify(alerts, never()).save(alert2);
        assertThat(alert1.getSourceId()).isEqualTo(7L);
        assertThat(alert1.getAlertType()).isEqualTo("NEWS");
        assertThat(alert1.getFetchedAt()).isEqualTo(NOW);
        verify(bus).publish(new AlertStored(11, 7, "NEWS"));
        verify(sources).saveStatus(7, NOW, "OK: 1 new of 2", "e1", "lm1");
    }

    @Test
    void notModifiedSavesStatusAndStoresNothing() {
        when(fetcher.fetch(source, http)).thenReturn(FetchResult.unchanged());

        assertThat(service.poll(source)).isZero();

        verify(sources).saveStatus(7, NOW, "NOT_MODIFIED", null, null);
        verify(alerts, never()).save(any());
    }

    @Test
    void failureSavesErrorStatusAndDoesNotThrow() {
        when(fetcher.fetch(source, http)).thenThrow(new IllegalStateException("HTTP 503"));

        assertThat(service.poll(source)).isZero();

        verify(sources).saveStatus(eq(7L), eq(NOW), eq("ERROR: HTTP 503"), isNull(), isNull());
    }

    @Test
    void sourceKindWithoutFetcherGivesErrorStatus() {
        Source nws = source(8, "NATURAL_DISASTER", SourceKind.NWS, null);

        assertThat(service.poll(nws)).isZero();

        verify(sources).saveStatus(eq(8L), eq(NOW), eq("ERROR: No fetcher for kind NWS"), isNull(), isNull());
    }

    @Test
    void pollsOnlyDueSources() {
        Source recent = source(9, "NEWS", SourceKind.RSS, NOW.minusSeconds(10));
        when(sources.findByEnabledTrueOrderByIdAsc()).thenReturn(List.of(source, recent));
        when(fetcher.fetch(source, http)).thenReturn(new FetchResult(false, List.of(alert1), null, null));

        assertThat(service.pollDueSources()).isEqualTo(1);

        verify(fetcher, never()).fetch(recent, http);
    }
}
