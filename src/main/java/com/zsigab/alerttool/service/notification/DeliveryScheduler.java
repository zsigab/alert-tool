package com.zsigab.alerttool.service.notification;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Starts the dispatch of the due deliveries at a fixed delay. Single instance only. */
@Component
@ConditionalOnProperty(name = "alerttool.notification.enabled", havingValue = "true", matchIfMissing = true)
public class DeliveryScheduler {

    private final DeliveryDispatcher dispatcher;

    public DeliveryScheduler(DeliveryDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    @Scheduled(initialDelayString = "PT5S", fixedDelayString = "${alerttool.notification.tick:PT1S}")
    public void tick() {
        dispatcher.dispatchDue();
    }
}
