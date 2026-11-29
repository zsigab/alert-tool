package com.zsigab.alerttool.source;

import java.time.Duration;
import java.time.Instant;

/** A row of the table {@code source}. */
public record Source(
    long id,
    String alertType,
    SourceKind kind,
    String name,
    String url,
    Long ownerId,
    boolean enabled,
    int pollIntervalSeconds,
    Instant lastPolledAt,
    String lastStatus,
    String etag,
    String lastModified) {

    /** True if the source was never polled, or the poll interval is over. */
    public boolean isDue(Instant now) {
        return lastPolledAt == null || !now.isBefore(lastPolledAt.plus(Duration.ofSeconds(pollIntervalSeconds)));
    }
}
