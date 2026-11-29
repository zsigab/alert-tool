package com.zsigab.alerttool.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class SourceTest {

    private static Source polledAt(Instant lastPolledAt) {
        Source source = new Source("NEWS", SourceKind.RSS, "n", "http://x", 300);
        source.setLastPolledAt(lastPolledAt);
        return source;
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
