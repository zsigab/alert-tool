package com.zsigab.alerttool.service.notification;

import com.zsigab.alerttool.model.Subscription;
import com.zsigab.alerttool.repository.ChannelRepository;
import com.zsigab.alerttool.repository.DeliveryRepository;
import com.zsigab.alerttool.service.AlertStored;
import com.zsigab.alerttool.service.subscription.SubscriptionMatcher;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * Makes the {@code PENDING} deliveries for a new alert: one for each matching subscription and
 * each enabled channel of that subscription. The unique key of the table stops a second row, so
 * a repeated call is safe. It does not send anything. {@link DeliveryDispatcher} sends.
 */
@Service
public class DeliveryPlanner {

    private static final Logger LOG = LoggerFactory.getLogger(DeliveryPlanner.class);

    private final SubscriptionMatcher matcher;
    private final ChannelRepository channels;
    private final DeliveryRepository deliveries;
    private final Clock clock;

    @Autowired
    public DeliveryPlanner(SubscriptionMatcher matcher, ChannelRepository channels, DeliveryRepository deliveries) {
        this(matcher, channels, deliveries, Clock.systemUTC());
    }

    DeliveryPlanner(SubscriptionMatcher matcher, ChannelRepository channels, DeliveryRepository deliveries,
                    Clock clock) {
        this.matcher = matcher;
        this.channels = channels;
        this.deliveries = deliveries;
        this.clock = clock;
    }

    /**
     * Handles the event of a stored alert. It catches all errors, because the publisher is the
     * ingest job and a planning error must not stop the ingest of the other alerts.
     */
    @EventListener
    public void onAlertStored(AlertStored event) {
        try {
            plan(event.alertId());
        } catch (RuntimeException e) {
            LOG.error("Planning of the deliveries for alert {} failed: {}", event.alertId(), e.getClass().getSimpleName());
        }
    }

    /** Makes the missing deliveries for the alert. Returns the number of new rows. */
    public int plan(long alertId) {
        Instant now = clock.instant();
        int created = 0;
        for (Subscription subscription : matcher.findMatches(alertId)) {
            // One failed subscription must not stop the others. The error shows the type only.
            try {
                for (Long channelId : channels.findEnabledIdsBySubscriptionId(subscription.getId())) {
                    created += deliveries.insertIfAbsent(subscription.getId(), alertId, channelId, now);
                }
            } catch (RuntimeException e) {
                LOG.error("Planning of the deliveries for alert {} and subscription {} failed: {}",
                    alertId, subscription.getId(), e.getClass().getSimpleName());
            }
        }
        return created;
    }
}
