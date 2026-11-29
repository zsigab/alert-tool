package com.zsigab.alerttool.service.notification;

import com.zsigab.alerttool.model.Alert;
import com.zsigab.alerttool.model.Channel;
import com.zsigab.alerttool.model.ChannelType;
import com.zsigab.alerttool.model.Delivery;
import com.zsigab.alerttool.model.DeliveryStatus;
import com.zsigab.alerttool.repository.AlertRepository;
import com.zsigab.alerttool.repository.ChannelRepository;
import com.zsigab.alerttool.repository.DeliveryRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/**
 * Sends the due deliveries. A delivery that fails gets a new try after the wait of
 * {@link BackoffPolicy}. After the last try, or after an error that a retry cannot fix, the
 * status is {@code FAILED} with the error text. One failed delivery does not stop the others.
 * Only one scheduler thread calls it (single instance). The send runs outside a database transaction.
 */
@Service
public class DeliveryDispatcher {

    private static final Logger LOG = LoggerFactory.getLogger(DeliveryDispatcher.class);
    private static final int MAX_ERROR_LENGTH = 500;

    private final DeliveryRepository deliveries;
    private final ChannelRepository channels;
    private final AlertRepository alerts;
    private final BackoffPolicy backoff;
    private final Map<ChannelType, NotificationSender> senders = new EnumMap<>(ChannelType.class);
    private final int batchSize;
    private final Clock clock;

    @Autowired
    public DeliveryDispatcher(DeliveryRepository deliveries, ChannelRepository channels, AlertRepository alerts,
                              BackoffPolicy backoff, List<NotificationSender> senderList,
                              @Value("${alerttool.notification.batch-size:50}") int batchSize) {
        this(deliveries, channels, alerts, backoff, senderList, batchSize, Clock.systemUTC());
    }

    DeliveryDispatcher(DeliveryRepository deliveries, ChannelRepository channels, AlertRepository alerts,
                       BackoffPolicy backoff, List<NotificationSender> senderList, int batchSize, Clock clock) {
        this.deliveries = deliveries;
        this.channels = channels;
        this.alerts = alerts;
        this.backoff = backoff;
        this.batchSize = batchSize;
        this.clock = clock;
        senderList.forEach(s -> senders.put(s.channelType(), s));
    }

    /** Sends the deliveries that are due now. Returns the number of deliveries that it handled. */
    public int dispatchDue() {
        List<Delivery> due = deliveries.findByStatusAndNextAttemptAtLessThanEqualOrderByNextAttemptAtAscIdAsc(
            DeliveryStatus.PENDING, clock.instant(), PageRequest.of(0, batchSize));
        for (Delivery delivery : due) {
            try {
                dispatch(delivery);
            } catch (RuntimeException e) {
                LOG.error("Dispatch of delivery {} failed: {}", delivery.getId(), e.getClass().getSimpleName());
            }
        }
        return due.size();
    }

    /** Makes one try for the delivery and saves the new state. */
    void dispatch(Delivery delivery) {
        try {
            send(delivery);
            delivery.markSent(clock.instant());
        } catch (NotificationException e) {
            fail(delivery, e.getMessage(), e.isRetryable());
        } catch (RuntimeException e) {
            // The cause can be a database or a library error. Show the type only: the text can hold a secret.
            LOG.warn("Send for delivery {} failed: {}", delivery.getId(), e.getClass().getSimpleName());
            fail(delivery, "Unexpected error: " + e.getClass().getSimpleName(), true);
        }
        deliveries.save(delivery);
    }

    private void send(Delivery delivery) {
        Channel channel = channels.findById(delivery.getChannelId()).orElse(null);
        if (channel == null || !channel.isEnabled()) {
            throw new NotificationException("The channel does not exist or is disabled.", false);
        }
        Alert alert = alerts.findById(delivery.getAlertId()).orElse(null);
        if (alert == null) {
            throw new NotificationException("The alert does not exist.", false);
        }
        NotificationSender sender = senders.get(channel.getType());
        if (sender == null) {
            throw new NotificationException("No sender for channel type " + channel.getType() + ".", false);
        }
        sender.send(channel, alert);
    }

    private void fail(Delivery delivery, String message, boolean retryable) {
        String error = message == null ? "Unknown error" : message;
        if (error.length() > MAX_ERROR_LENGTH) {
            error = error.substring(0, MAX_ERROR_LENGTH);
        }
        int attemptsAfter = delivery.getAttempts() + 1;
        if (!retryable || backoff.isExhausted(attemptsAfter)) {
            delivery.markFailed(error);
        } else {
            delivery.markRetry(clock.instant().plus(backoff.delayAfter(attemptsAfter)), error);
        }
    }
}
