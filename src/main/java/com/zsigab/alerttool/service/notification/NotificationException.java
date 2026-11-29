package com.zsigab.alerttool.service.notification;

/**
 * A sender throws this when it cannot send. The message goes to the delivery log, so it must not
 * contain a secret such as a webhook URL. {@code retryable} tells the dispatcher if a new try can work.
 */
public class NotificationException extends RuntimeException {

    private final boolean retryable;

    public NotificationException(String message, boolean retryable) {
        super(message);
        this.retryable = retryable;
    }

    public NotificationException(String message, boolean retryable, Throwable cause) {
        super(message, cause);
        this.retryable = retryable;
    }

    public boolean isRetryable() {
        return retryable;
    }
}
