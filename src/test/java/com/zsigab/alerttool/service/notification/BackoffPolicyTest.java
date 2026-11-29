package com.zsigab.alerttool.service.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class BackoffPolicyTest {

    private final BackoffPolicy policy = new BackoffPolicy(Duration.ofSeconds(1), 5);

    @Test
    void waitDoublesAfterEachTry() {
        assertThat(policy.delayAfter(1)).isEqualTo(Duration.ofSeconds(1));
        assertThat(policy.delayAfter(2)).isEqualTo(Duration.ofSeconds(2));
        assertThat(policy.delayAfter(3)).isEqualTo(Duration.ofSeconds(4));
        assertThat(policy.delayAfter(4)).isEqualTo(Duration.ofSeconds(8));
        assertThat(policy.delayAfter(5)).isEqualTo(Duration.ofSeconds(16));
    }

    @Test
    void deliveryIsExhaustedAfterTheMaximumNumberOfTries() {
        assertThat(policy.isExhausted(4)).isFalse();
        assertThat(policy.isExhausted(5)).isTrue();
        assertThat(policy.isExhausted(6)).isTrue();
        assertThat(policy.maxAttempts()).isEqualTo(5);
    }

    @Test
    void firstWaitIsConfigurable() {
        assertThat(new BackoffPolicy(Duration.ofMillis(500), 3).delayAfter(3)).isEqualTo(Duration.ofSeconds(2));
    }

    @Test
    void waitHasAnUpperLimit() {
        assertThat(policy.delayAfter(500)).isEqualTo(Duration.ofDays(1));
    }

    @Test
    void badValuesAreRejected() {
        assertThatThrownBy(() -> policy.delayAfter(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BackoffPolicy(Duration.ZERO, 5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BackoffPolicy(Duration.ofSeconds(1), 0))
            .isInstanceOf(IllegalArgumentException.class);
    }
}
