package com.zsigab.alerttool.service.retention;

import com.zsigab.alerttool.repository.AlertRepository;
import com.zsigab.alerttool.repository.DeliveryRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes old alerts and their deliveries. An alert is old if the app fetched it before the cut-off time.
 * The cut-off time is "now" minus the retention days.
 */
@Service
public class RetentionService {

    private static final Logger LOG = LoggerFactory.getLogger(RetentionService.class);

    private final AlertRepository alerts;
    private final DeliveryRepository deliveries;
    private final Duration retention;
    private final Clock clock;

    @Autowired
    public RetentionService(AlertRepository alerts, DeliveryRepository deliveries,
                            @Value("${alerttool.retention.days:30}") int days) {
        this(alerts, deliveries, days, Clock.systemUTC());
    }

    RetentionService(AlertRepository alerts, DeliveryRepository deliveries, int days, Clock clock) {
        if (days < 1) {
            throw new IllegalArgumentException("alerttool.retention.days must be 1 or more");
        }
        this.alerts = alerts;
        this.deliveries = deliveries;
        this.retention = Duration.ofDays(days);
        this.clock = clock;
    }

    /** Deletes the deliveries first, then the alerts. Both steps run in one transaction. Gives the number of alerts deleted. */
    @Transactional
    public int purge() {
        Instant cutoff = clock.instant().minus(retention);
        int deletedDeliveries = deliveries.deleteByAlertFetchedBefore(cutoff);
        int deletedAlerts = alerts.deleteByFetchedAtBefore(cutoff);
        LOG.info("Retention purge: deleted {} alerts and {} deliveries older than {}",
            deletedAlerts, deletedDeliveries, cutoff);
        return deletedAlerts;
    }
}
