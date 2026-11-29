package com.zsigab.alerttool.service.notification;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The retry rule. The wait after try n is {@code initial * 2^(n-1)}: 1 s, 2 s, 4 s, 8 s, 16 s with the
 * defaults. After {@code maxAttempts} tries (default 6) the delivery is {@code FAILED}.
 */
@Component
public class BackoffPolicy {

    private static final Duration MAX_DELAY = Duration.ofDays(1);

    private final Duration initial;
    private final int maxAttempts;

    public BackoffPolicy(@Value("${alerttool.notification.backoff-initial:PT1S}") Duration initial,
                         @Value("${alerttool.notification.max-attempts:6}") int maxAttempts) {
        if (initial.isNegative() || initial.isZero()) {
            throw new IllegalArgumentException("The first wait must be more than 0.");
        }
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("The maximum number of tries must be at least 1.");
        }
        this.initial = initial;
        this.maxAttempts = maxAttempts;
    }

    public int maxAttempts() {
        return maxAttempts;
    }

    /** True if a delivery with this number of finished tries gets no new try. */
    public boolean isExhausted(int attempts) {
        return attempts >= maxAttempts;
    }

    /** The wait after the given number of finished tries (1 or more). It has an upper limit of one day. */
    public Duration delayAfter(int attempts) {
        if (attempts < 1) {
            throw new IllegalArgumentException("The number of tries must be at least 1.");
        }
        int shift = Math.min(attempts - 1, 30);
        Duration delay = initial.multipliedBy(1L << shift);
        return delay.compareTo(MAX_DELAY) > 0 ? MAX_DELAY : delay;
    }
}
