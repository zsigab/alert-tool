package com.zsigab.alerttool.alert;

/**
 * Passes new alerts to the consumers. The first implementation uses in-process Spring events.
 * A later implementation can use a message broker.
 */
public interface AlertBus {

    void publish(AlertStored event);
}
