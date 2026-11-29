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

/** The ChannelService with the default Slack prefix must reject look-alike hosts. */
class ChannelServiceLookAlikeUrlTest {

    private final ChannelRepository channels = mock(ChannelRepository.class);
    private final ChannelService service =
        new ChannelService(channels, new SlackWebhookSender("https://hooks.slack.com/", "ua"));

    @Test
    void lookAlikeHostsAreRejected() {
        String[] bad = {
            "https://hooks.slack.com.evil.example/x",
            "https://hooks.slack.com@evil.example/",
            "https://hooks.slack.com@evil.example/services/T/B/x",
            "https://hooks.slack.com:pw@evil.example/services/T/B/x",
            "https://evil.example/https://hooks.slack.com/services/T/B/x",
            "https://evil.example/?u=https://hooks.slack.com/",
            "https://evil.example#@hooks.slack.com/services/T/B/x",
            "https://hooks.slack.com.evil.example/services/T/B/x",
            "https://hooks.slack.com:444/services/T/B/x",
            "https://hooks.slack.com\\@evil.example/services/T/B/x",
            "https://xhooks.slack.com/services/T/B/x",
            "http://hooks.slack.com/services/T/B/x",
            "https://hooks.slack.com/services/T/B/x#frag",
            "ftp://hooks.slack.com/services/T/B/x",
            "//hooks.slack.com/services/T/B/x",
            "https://hooks.slack.com",
            "https://hooks.slack.com/services/../api/x",
            "https://hooks.slack.com/services/%2e%2e/api/x",
            "https://hooks.slack.com/services/%2E%2E/api/x",
            "https://hooks.slack.com/services/.%2e/api/x",
            "https://hooks.slack.com/services/%2e./api/x",
            "https://hooks.slack.com/services/./T/B/x",
        };
        for (String url : bad) {
            assertThatThrownBy(() -> service.create(1, ChannelType.SLACK, url))
                .as(url).isInstanceOf(IllegalArgumentException.class);
        }
        verify(channels, never()).save(any());
    }

    @Test
    void realSlackUrlIsAccepted() {
        when(channels.save(any(Channel.class))).thenAnswer(inv -> inv.getArgument(0));

        Channel channel = service.create(1, ChannelType.SLACK, "https://hooks.slack.com/services/T000/B000/XXXX");

        assertThat(channel.getTarget()).isEqualTo("https://hooks.slack.com/services/T000/B000/XXXX");
    }
}
