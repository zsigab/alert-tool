package com.zsigab.alerttool.service;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/** {@link AlertBus} that uses Spring application events. */
@Component
public class SpringEventAlertBus implements AlertBus {

    private final ApplicationEventPublisher publisher;

    public SpringEventAlertBus(ApplicationEventPublisher publisher) {
        this.publisher = publisher;
    }

    @Override
    public void publish(AlertStored event) {
        publisher.publishEvent(event);
    }
}
