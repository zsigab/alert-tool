package com.zsigab.alerttool.service.retention;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zsigab.alerttool.repository.AlertRepository;
import com.zsigab.alerttool.repository.DeliveryRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class RetentionServiceTest {

    private static final Instant NOW = Instant.parse("2026-06-30T12:00:00Z");
    private final AlertRepository alerts = mock(AlertRepository.class);
    private final DeliveryRepository deliveries = mock(DeliveryRepository.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    @Test
    void purgeUsesTheCutoffOfNowMinusTheDays() {
        Instant cutoff = Instant.parse("2026-05-31T12:00:00Z");
        when(deliveries.deleteByAlertFetchedBefore(cutoff)).thenReturn(7);
        when(alerts.deleteByFetchedAtBefore(cutoff)).thenReturn(3);

        int deleted = new RetentionService(alerts, deliveries, 30, clock).purge();

        assertThat(deleted).isEqualTo(3);
        verify(deliveries).deleteByAlertFetchedBefore(cutoff);
        verify(alerts).deleteByFetchedAtBefore(cutoff);
    }

    @Test
    void purgeDeletesDeliveriesBeforeAlerts() {
        new RetentionService(alerts, deliveries, 1, clock).purge();

        InOrder order = inOrder(deliveries, alerts);
        order.verify(deliveries).deleteByAlertFetchedBefore(any());
        order.verify(alerts).deleteByFetchedAtBefore(any());
    }

    @Test
    void daysBelowOneAreNotAllowed() {
        assertThatThrownBy(() -> new RetentionService(alerts, deliveries, 0, clock))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void schedulerCallsThePurgeAndSurvivesAnError() {
        RetentionService service = mock(RetentionService.class);
        RetentionScheduler scheduler = new RetentionScheduler(service);
        scheduler.tick();
        verify(service).purge();

        when(service.purge()).thenThrow(new IllegalStateException("db down"));
        scheduler.tick();
        verify(service, org.mockito.Mockito.times(2)).purge();
    }
}
