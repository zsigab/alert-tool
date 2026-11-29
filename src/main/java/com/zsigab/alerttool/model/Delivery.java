package com.zsigab.alerttool.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * A row of the table {@code delivery}: one alert for one subscription on one channel. The
 * dispatcher changes the status with {@link #markSent}, {@link #markRetry} and {@link #markFailed}.
 * The planner makes the rows with an SQL insert, not with this class.
 */
@Entity
@Table(name = "delivery")
public class Delivery {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "subscription_id", nullable = false)
    private long subscriptionId;

    @Column(name = "alert_id", nullable = false)
    private long alertId;

    @Column(name = "channel_id", nullable = false)
    private long channelId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DeliveryStatus status = DeliveryStatus.PENDING;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "last_error")
    private String lastError;

    @Column(name = "sent_at")
    private Instant sentAt;

    protected Delivery() {
    }

    public Delivery(long subscriptionId, long alertId, long channelId, Instant nextAttemptAt) {
        this.subscriptionId = subscriptionId;
        this.alertId = alertId;
        this.channelId = channelId;
        this.nextAttemptAt = nextAttemptAt;
    }

    /** The send worked. Counts the try. */
    public void markSent(Instant now) {
        attempts++;
        status = DeliveryStatus.SENT;
        sentAt = now;
        lastError = null;
    }

    /** The send failed and the dispatcher will try again at {@code nextAttemptAt}. Counts the try. */
    public void markRetry(Instant nextAttemptAt, String error) {
        attempts++;
        this.nextAttemptAt = nextAttemptAt;
        this.lastError = error;
    }

    /** The send failed and the dispatcher will not try again. Counts the try. */
    public void markFailed(String error) {
        attempts++;
        status = DeliveryStatus.FAILED;
        lastError = error;
    }

    public Long getId() {
        return id;
    }

    public long getSubscriptionId() {
        return subscriptionId;
    }

    public long getAlertId() {
        return alertId;
    }

    public long getChannelId() {
        return channelId;
    }

    public DeliveryStatus getStatus() {
        return status;
    }

    public int getAttempts() {
        return attempts;
    }

    public Instant getNextAttemptAt() {
        return nextAttemptAt;
    }

    public String getLastError() {
        return lastError;
    }

    public Instant getSentAt() {
        return sentAt;
    }
}
