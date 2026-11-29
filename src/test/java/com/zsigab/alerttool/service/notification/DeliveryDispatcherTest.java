package com.zsigab.alerttool.service.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;
import com.zsigab.alerttool.model.Alert;
import com.zsigab.alerttool.model.Channel;
import com.zsigab.alerttool.model.ChannelType;
import com.zsigab.alerttool.model.Delivery;
import com.zsigab.alerttool.model.DeliveryStatus;
import com.zsigab.alerttool.repository.AlertRepository;
import com.zsigab.alerttool.repository.ChannelRepository;
import com.zsigab.alerttool.repository.DeliveryRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;

class DeliveryDispatcherTest {

    private static final Instant NOW = Instant.parse("2026-11-29T12:00:00Z");

    private final DeliveryRepository deliveries = mock(DeliveryRepository.class);
    private final ChannelRepository channels = mock(ChannelRepository.class);
    private final AlertRepository alerts = mock(AlertRepository.class);
    private final NotificationSender slack = mock(NotificationSender.class);
    private final Alert alert = new Alert("e1", "Quake", null, null, null, NOW, null, null, List.of(), List.of());
    private Channel channel = new Channel(1, ChannelType.SLACK, "https://hooks.slack.com/x", true);
    private DeliveryDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        when(slack.channelType()).thenReturn(ChannelType.SLACK);
        when(channels.findById(10L)).thenAnswer(inv -> Optional.of(channel));
        when(alerts.findById(20L)).thenReturn(Optional.of(alert));
        dispatcher = dispatcherAt(NOW);
    }

    private DeliveryDispatcher dispatcherAt(Instant now) {
        return new DeliveryDispatcher(deliveries, channels, alerts, new BackoffPolicy(Duration.ofSeconds(1), 5),
            List.of(slack), 50, Clock.fixed(now, ZoneOffset.UTC));
    }

    private Delivery delivery() {
        return new Delivery(1, 20, 10, NOW);
    }

    @Test
    void successMarksSent() {
        Delivery delivery = delivery();

        dispatcher.dispatch(delivery);

        verify(slack).send(channel, alert);
        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.SENT);
        assertThat(delivery.getAttempts()).isEqualTo(1);
        assertThat(delivery.getSentAt()).isEqualTo(NOW);
        verify(deliveries).save(delivery);
    }

    @Test
    void retryableFailureSchedulesTheNextTryWithBackoff() {
        doThrow(new NotificationException("HTTP 500", true)).when(slack).send(any(), any());
        Delivery delivery = delivery();

        dispatcher.dispatch(delivery);

        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(delivery.getAttempts()).isEqualTo(1);
        assertThat(delivery.getNextAttemptAt()).isEqualTo(NOW.plusSeconds(1));
        assertThat(delivery.getLastError()).isEqualTo("HTTP 500");
    }

    @Test
    void failsAfterTheConfiguredMaximumOfFiveTriesWithTheDelaysOneTwoFourEight() {
        doThrow(new NotificationException("down", true)).when(slack).send(any(), any());
        Delivery delivery = delivery();
        Instant now = NOW;
        long[] expectedDelays = {1, 2, 4, 8};

        for (long expected : expectedDelays) {
            dispatcherAt(now).dispatch(delivery);
            assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.PENDING);
            assertThat(delivery.getNextAttemptAt()).isEqualTo(now.plusSeconds(expected));
            now = delivery.getNextAttemptAt();
        }
        dispatcherAt(now).dispatch(delivery);

        assertThat(delivery.getAttempts()).isEqualTo(5);
        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.FAILED);
        assertThat(delivery.getLastError()).isEqualTo("down");
    }

    @Test
    void errorThatRetryCannotFixFailsAtOnce() {
        doThrow(new NotificationException("HTTP 404", false)).when(slack).send(any(), any());
        Delivery delivery = delivery();

        dispatcher.dispatch(delivery);

        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.FAILED);
        assertThat(delivery.getAttempts()).isEqualTo(1);
    }

    @Test
    void unexpectedErrorIsRetriedAndShowsOnlyTheType() {
        doThrow(new IllegalStateException("https://hooks.slack.com/secret")).when(slack).send(any(), any());
        Delivery delivery = delivery();

        dispatcher.dispatch(delivery);

        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(delivery.getLastError()).isEqualTo("Unexpected error: IllegalStateException")
            .doesNotContain("secret");
    }

    @Test
    void missingOrDisabledChannelFailsWithoutSend() {
        channel = new Channel(1, ChannelType.SLACK, "x", false);
        Delivery disabled = delivery();
        dispatcher.dispatch(disabled);
        Delivery missing = new Delivery(1, 20, 99, NOW);
        when(channels.findById(99L)).thenReturn(Optional.empty());
        dispatcher.dispatch(missing);

        assertThat(disabled.getStatus()).isEqualTo(DeliveryStatus.FAILED);
        assertThat(missing.getStatus()).isEqualTo(DeliveryStatus.FAILED);
        verify(slack, never()).send(any(), any());
    }

    @Test
    void missingAlertFails() {
        Delivery delivery = new Delivery(1, 404, 10, NOW);
        when(alerts.findById(404L)).thenReturn(Optional.empty());

        dispatcher.dispatch(delivery);

        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.FAILED);
        assertThat(delivery.getLastError()).contains("alert");
    }

    @Test
    void channelWithoutSenderFails() {
        channel = new Channel(1, ChannelType.EMAIL, "a@b.c", true);
        Delivery delivery = delivery();

        dispatcher.dispatch(delivery);

        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.FAILED);
        assertThat(delivery.getLastError()).contains("EMAIL");
    }

    @Test
    void longErrorTextIsCut() {
        doThrow(new NotificationException("x".repeat(2000), false)).when(slack).send(any(), any());
        Delivery delivery = delivery();

        dispatcher.dispatch(delivery);

        assertThat(delivery.getLastError()).hasSize(500);
    }

    @Test
    void dispatchDueHandlesEachDeliveryEvenIfOneBreaks() {
        Delivery first = delivery();
        Delivery second = delivery();
        when(deliveries.findByStatusAndNextAttemptAtLessThanEqualOrderByNextAttemptAtAscIdAsc(
            eq(DeliveryStatus.PENDING), eq(NOW), any(Pageable.class))).thenReturn(List.of(first, second));
        when(deliveries.save(first)).thenThrow(new IllegalStateException("db down"));

        int handled = dispatcher.dispatchDue();

        assertThat(handled).isEqualTo(2);
        assertThat(second.getStatus()).isEqualTo(DeliveryStatus.SENT);
    }

    @Test
    void logsShowOnlyTheExceptionType() {
        Logger logger = (Logger) LoggerFactory.getLogger(DeliveryDispatcher.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            doThrow(new IllegalStateException("secret-text")).when(slack).send(any(), any());
            dispatcher.dispatch(delivery());
            when(deliveries.findByStatusAndNextAttemptAtLessThanEqualOrderByNextAttemptAtAscIdAsc(
                any(), any(), any(Pageable.class))).thenReturn(List.of(delivery()));
            when(deliveries.save(any())).thenThrow(new IllegalStateException("secret-text"));
            dispatcher.dispatchDue();
        } finally {
            logger.detachAppender(appender);
        }

        assertThat(appender.list).hasSize(3);
        for (ILoggingEvent event : appender.list) {
            assertThat(event.getFormattedMessage()).contains("IllegalStateException").doesNotContain("secret-text");
            assertThat(event.getThrowableProxy()).isNull();
        }
    }
}
