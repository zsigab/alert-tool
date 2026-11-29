package com.zsigab.alerttool.service.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zsigab.alerttool.model.Channel;
import com.zsigab.alerttool.model.ChannelType;
import com.zsigab.alerttool.repository.ChannelRepository;
import org.junit.jupiter.api.Test;

class ChannelServiceTest {

    private final ChannelRepository channels = mock(ChannelRepository.class);
    private final ChannelService service =
        new ChannelService(channels, new SlackWebhookSender("https://hooks.slack.com/", "ua"));

    @Test
    void savesAValidEmailChannelTrimmed() {
        when(channels.save(any(Channel.class))).thenAnswer(inv -> inv.getArgument(0));

        Channel channel = service.create(7, ChannelType.EMAIL, " user@example.com ");

        assertThat(channel.getTarget()).isEqualTo("user@example.com");
        assertThat(channel.getUserId()).isEqualTo(7);
        assertThat(channel.isEnabled()).isTrue();
    }

    @Test
    void savesAValidSlackChannel() {
        when(channels.save(any(Channel.class))).thenAnswer(inv -> inv.getArgument(0));

        Channel channel = service.create(7, ChannelType.SLACK, "https://hooks.slack.com/services/T/B/x");

        assertThat(channel.getType()).isEqualTo(ChannelType.SLACK);
    }

    @Test
    void rejectsBadTargets() {
        for (String bad : new String[] {"", "  ", "no-at-sign", "a@b", "a b@c.de", "a@b.c, d@e.f", "a@b.c\nBcc: x@y.z"}) {
            assertThatThrownBy(() -> service.create(1, ChannelType.EMAIL, bad))
                .isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> service.create(1, ChannelType.SLACK, "https://example.org/hook"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.create(1, ChannelType.SLACK, "http://hooks.slack.com/x"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.create(1, null, "a@b.cd")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.create(1, ChannelType.EMAIL, null))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.create(1, ChannelType.EMAIL, "a@b.cd".repeat(100)))
            .isInstanceOf(IllegalArgumentException.class);
        verify(channels, never()).save(any());
    }

    @Test
    void channelToStringHidesTheTarget() {
        Channel channel = new Channel(1, ChannelType.SLACK, "https://hooks.slack.com/secret", true);

        assertThat(channel.toString()).doesNotContain("secret");
    }
}
