package com.zsigab.alerttool.source;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class SourceTest {

    private static Source polledAt(Instant lastPolledAt) {
        return new Source(1, "NEWS", SourceKind.RSS, "n", "http://x", null, true, 300, lastPolledAt, null, null, null);
    }

    @Test
    void neverPolledSourceIsDue() {
        assertThat(polledAt(null).isDue(Instant.parse("2026-11-29T12:00:00Z"))).isTrue();
    }

    @Test
    void sourceIsNotDueBeforeTheIntervalEnds() {
        Instant polled = Instant.parse("2026-11-29T12:00:00Z");
        assertThat(polledAt(polled).isDue(polled.plusSeconds(299))).isFalse();
    }

    @Test
    void sourceIsDueWhenTheIntervalEnds() {
        Instant polled = Instant.parse("2026-11-29T12:00:00Z");
        assertThat(polledAt(polled).isDue(polled.plusSeconds(300))).isTrue();
    }
}
