package com.zsigab.alerttool.service.retention;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Starts the retention purge at a fixed delay. Single instance only. */
@Component
@ConditionalOnProperty(name = "alerttool.retention.enabled", havingValue = "true", matchIfMissing = true)
public class RetentionScheduler {

    private static final Logger LOG = LoggerFactory.getLogger(RetentionScheduler.class);

    private final RetentionService retention;

    public RetentionScheduler(RetentionService retention) {
        this.retention = retention;
    }

    /** A failed purge is logged. The next run tries again. */
    @Scheduled(initialDelayString = "PT1M", fixedDelayString = "${alerttool.retention.interval:PT6H}")
    public void tick() {
        try {
            retention.purge();
        } catch (RuntimeException e) {
            LOG.error("Retention purge failed: {}", e.getClass().getName());
        }
    }
}
