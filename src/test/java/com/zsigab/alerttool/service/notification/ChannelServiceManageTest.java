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
import com.zsigab.alerttool.service.ConflictException;
import com.zsigab.alerttool.service.NotFoundException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Tests the channel limit, the list, the on/off switch and the delete of {@link ChannelService}. */
class ChannelServiceManageTest {

    private final ChannelRepository repo = mock(ChannelRepository.class);
    private final SlackWebhookSender slack = mock(SlackWebhookSender.class);
    private final ChannelService service = new ChannelService(repo, slack, 2);

    @Test
    void createStopsAtTheLimit() {
        when(repo.countByUserId(1L)).thenReturn(2L);

        assertThatThrownBy(() -> service.create(1L, ChannelType.EMAIL, "a@example.com"))
            .isInstanceOf(ConflictException.class);
        verify(repo, never()).save(any());
    }

    @Test
    void createWorksBelowTheLimit() {
        when(repo.countByUserId(1L)).thenReturn(1L);
        when(repo.save(any(Channel.class))).thenAnswer(i -> i.getArgument(0));

        assertThat(service.create(1L, ChannelType.EMAIL, "a@example.com").isEnabled()).isTrue();
    }

    @Test
    void listGivesTheChannelsOfTheUser() {
        Channel c = new Channel(1L, ChannelType.EMAIL, "a@example.com", true);
        when(repo.findByUserIdOrderByIdAsc(1L)).thenReturn(List.of(c));

        assertThat(service.list(1L)).containsExactly(c);
    }

    @Test
    void setEnabledAndDeleteWorkOnlyOnOwnChannels() {
        Channel mine = new Channel(1L, ChannelType.EMAIL, "a@example.com", true);
        Channel other = new Channel(2L, ChannelType.EMAIL, "b@example.com", true);
        when(repo.findById(10L)).thenReturn(Optional.of(mine));
        when(repo.findById(11L)).thenReturn(Optional.of(other));
        when(repo.save(any(Channel.class))).thenAnswer(i -> i.getArgument(0));

        assertThat(service.setEnabled(1L, 10L, false).isEnabled()).isFalse();
        assertThatThrownBy(() -> service.setEnabled(1L, 11L, false)).isInstanceOf(NotFoundException.class);
        assertThat(other.isEnabled()).isTrue();
        assertThatThrownBy(() -> service.delete(1L, 11L)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.delete(1L, 12L)).isInstanceOf(NotFoundException.class);
        service.delete(1L, 10L);
        verify(repo).delete(mine);
        verify(repo, never()).delete(other);
    }
}
