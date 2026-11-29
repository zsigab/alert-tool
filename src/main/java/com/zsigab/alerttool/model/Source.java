package com.zsigab.alerttool.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;

/**
 * A row of the table {@code source}. The column {@code config} is not mapped, because no code
 * uses it yet. The ingest service saves the poll status with {@code SourceRepository.saveStatus}.
 * That update writes only the status columns, so a poll does not overwrite a change of an admin
 * (for example {@code enabled}).
 */
@Entity
@Table(name = "source")
public class Source {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "alert_type", nullable = false)
    private String alertType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SourceKind kind;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String url;

    @Column(name = "owner_id")
    private Long ownerId;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "poll_interval_seconds", nullable = false)
    private int pollIntervalSeconds = 300;

    @Column(name = "last_polled_at")
    private Instant lastPolledAt;

    @Column(name = "last_status")
    private String lastStatus;

    private String etag;

    @Column(name = "last_modified")
    private String lastModified;

    protected Source() {
    }

    public Source(String alertType, SourceKind kind, String name, String url, int pollIntervalSeconds) {
        this.alertType = alertType;
        this.kind = kind;
        this.name = name;
        this.url = url;
        this.pollIntervalSeconds = pollIntervalSeconds;
    }

    /** Makes a source that a user owns (custom RSS). */
    public Source(String alertType, SourceKind kind, String name, String url, int pollIntervalSeconds,
                  long ownerId) {
        this(alertType, kind, name, url, pollIntervalSeconds);
        this.ownerId = ownerId;
    }

    /** True if the source was never polled, or the poll interval is over. */
    public boolean isDue(Instant now) {
        return lastPolledAt == null || !now.isBefore(lastPolledAt.plus(Duration.ofSeconds(pollIntervalSeconds)));
    }

    public Long getId() {
        return id;
    }

    public String getAlertType() {
        return alertType;
    }

    public SourceKind getKind() {
        return kind;
    }

    public String getName() {
        return name;
    }

    public String getUrl() {
        return url;
    }

    public Long getOwnerId() {
        return ownerId;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public int getPollIntervalSeconds() {
        return pollIntervalSeconds;
    }

    public Instant getLastPolledAt() {
        return lastPolledAt;
    }

    public void setLastPolledAt(Instant lastPolledAt) {
        this.lastPolledAt = lastPolledAt;
    }

    public String getLastStatus() {
        return lastStatus;
    }

    public String getEtag() {
        return etag;
    }

    public String getLastModified() {
        return lastModified;
    }
}
