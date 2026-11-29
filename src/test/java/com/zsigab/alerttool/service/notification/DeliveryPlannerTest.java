package com.zsigab.alerttool.service.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;
import com.zsigab.alerttool.model.LocationMode;
import com.zsigab.alerttool.model.Subscription;
import com.zsigab.alerttool.repository.ChannelRepository;
import com.zsigab.alerttool.repository.DeliveryRepository;
import com.zsigab.alerttool.service.AlertStored;
import com.zsigab.alerttool.service.subscription.SubscriptionMatcher;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class DeliveryPlannerTest {

    private static final Instant NOW = Instant.parse("2026-11-29T12:00:00Z");

    private final SubscriptionMatcher matcher = mock(SubscriptionMatcher.class);
    private final ChannelRepository channels = mock(ChannelRepository.class);
    private final DeliveryRepository deliveries = mock(DeliveryRepository.class);
    private final DeliveryPlanner planner =
        new DeliveryPlanner(matcher, channels, deliveries, Clock.fixed(NOW, ZoneOffset.UTC));

    private static Subscription subscription(long id) {
        Subscription s = new Subscription(1, "s", "NEWS", null, List.of(), null, LocationMode.NONE, List.of(),
            List.of(), null, null, null, true, NOW);
        ReflectionTestUtils.setField(s, "id", id);
        return s;
    }

    @Test
    void makesOneDeliveryForEachMatchAndChannel() {
        when(matcher.findMatches(5L)).thenReturn(List.of(subscription(1), subscription(2)));
        when(channels.findEnabledIdsBySubscriptionId(1L)).thenReturn(List.of(10L, 11L));
        when(channels.findEnabledIdsBySubscriptionId(2L)).thenReturn(List.of(10L));
        when(deliveries.insertIfAbsent(anyLong(), anyLong(), anyLong(), any())).thenReturn(1);

        int created = planner.plan(5);

        assertThat(created).isEqualTo(3);
        verify(deliveries).insertIfAbsent(1, 5, 10, NOW);
        verify(deliveries).insertIfAbsent(1, 5, 11, NOW);
        verify(deliveries).insertIfAbsent(2, 5, 10, NOW);
    }

    @Test
    void existingRowsAreNotCounted() {
        when(matcher.findMatches(5L)).thenReturn(List.of(subscription(1)));
        when(channels.findEnabledIdsBySubscriptionId(1L)).thenReturn(List.of(10L));
        when(deliveries.insertIfAbsent(anyLong(), anyLong(), anyLong(), any())).thenReturn(0);

        assertThat(planner.plan(5)).isZero();
    }

    @Test
    void noMatchMakesNoDelivery() {
        when(matcher.findMatches(5L)).thenReturn(List.of());

        assertThat(planner.plan(5)).isZero();
        verify(deliveries, never()).insertIfAbsent(anyLong(), anyLong(), anyLong(), any());
    }

    @Test
    void logsShowOnlyTheExceptionType() {
        Logger logger = (Logger) LoggerFactory.getLogger(DeliveryPlanner.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            when(matcher.findMatches(5L)).thenThrow(new IllegalStateException("secret-text"));
            planner.onAlertStored(new AlertStored(5, 1, "NEWS"));
            when(matcher.findMatches(6L)).thenReturn(List.of(subscription(1)));
            when(channels.findEnabledIdsBySubscriptionId(1L)).thenThrow(new IllegalStateException("secret-text"));
            planner.plan(6);
        } finally {
            logger.detachAppender(appender);
        }

        assertThat(appender.list).hasSize(2);
        for (ILoggingEvent event : appender.list) {
            assertThat(event.getFormattedMessage()).contains("IllegalStateException").doesNotContain("secret-text");
            assertThat(event.getThrowableProxy()).isNull();
        }
    }

    @Test
    void eventHandlerCatchesErrors() {
        when(matcher.findMatches(5L)).thenThrow(new IllegalStateException("db down"));

        planner.onAlertStored(new AlertStored(5, 1, "NEWS"));
    }

    @Test
    void eventHandlerPlansTheAlert() {
        when(matcher.findMatches(5L)).thenReturn(List.of(subscription(1)));
        when(channels.findEnabledIdsBySubscriptionId(1L)).thenReturn(List.of(10L));

        planner.onAlertStored(new AlertStored(5, 1, "NEWS"));

        verify(deliveries).insertIfAbsent(1, 5, 10, NOW);
    }

    @Test
    void oneFailedSubscriptionDoesNotStopTheOthers() {
        when(matcher.findMatches(5L)).thenReturn(List.of(subscription(1), subscription(2)));
        when(channels.findEnabledIdsBySubscriptionId(1L)).thenThrow(new IllegalStateException("db error"));
        when(channels.findEnabledIdsBySubscriptionId(2L)).thenReturn(List.of(10L));
        when(deliveries.insertIfAbsent(anyLong(), anyLong(), anyLong(), any())).thenReturn(1);

        assertThat(planner.plan(5)).isEqualTo(1);
        verify(deliveries).insertIfAbsent(2, 5, 10, NOW);
    }
}
