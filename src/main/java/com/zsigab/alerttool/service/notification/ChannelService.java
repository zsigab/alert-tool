package com.zsigab.alerttool.service.notification;

import com.zsigab.alerttool.model.Channel;
import com.zsigab.alerttool.model.ChannelType;
import com.zsigab.alerttool.repository.ChannelRepository;
import com.zsigab.alerttool.service.ConflictException;
import com.zsigab.alerttool.service.NotFoundException;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Makes channels for a user. It checks the target. The REST endpoints call it. */
@Service
public class ChannelService {

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s<>,;]+@[^@\\s<>,;]+\\.[^@\\s<>,;]+$");
    private static final int MAX_TARGET_LENGTH = 500;

    private final ChannelRepository channels;
    private final SlackWebhookSender slack;

    private final int maxChannels;

    @Autowired
    public ChannelService(ChannelRepository channels, SlackWebhookSender slack,
                          @Value("${alerttool.limits.max-channels:10}") int maxChannels) {
        this.channels = channels;
        this.slack = slack;
        this.maxChannels = maxChannels;
    }

    public ChannelService(ChannelRepository channels, SlackWebhookSender slack) {
        this(channels, slack, 10);
    }

    /** Gives the channels of the user, oldest first. */
    public List<Channel> list(long userId) {
        return channels.findByUserIdOrderByIdAsc(userId);
    }

    /** Turns a channel of the user on or off. Throws {@link NotFoundException} for another user's channel. */
    public Channel setEnabled(long userId, long id, boolean enabled) {
        Channel channel = own(userId, id);
        channel.setEnabled(enabled);
        return channels.save(channel);
    }

    /** Deletes a channel of the user. The database also deletes its links and deliveries. */
    public void delete(long userId, long id) {
        channels.delete(own(userId, id));
    }

    private Channel own(long userId, long id) {
        return channels.findById(id).filter(c -> c.getUserId() == userId)
            .orElseThrow(() -> new NotFoundException("The channel does not exist."));
    }

    /**
     * Saves a new enabled channel. Throws {@link IllegalArgumentException} if the email address or
     * the Slack webhook URL is not valid, and {@link ConflictException} if the user has too many channels.
     */
    public Channel create(long userId, ChannelType type, String target) {
        if (type == null || target == null || target.isBlank() || target.length() > MAX_TARGET_LENGTH) {
            throw new IllegalArgumentException("The channel needs a type and a target of up to "
                + MAX_TARGET_LENGTH + " characters.");
        }
        String value = target.trim();
        switch (type) {
            case EMAIL -> {
                if (!EMAIL.matcher(value).matches()) {
                    throw new IllegalArgumentException("The email address is not valid.");
                }
            }
            case SLACK -> {
                if (!slack.isAllowedUrl(value)) {
                    throw new IllegalArgumentException("The Slack webhook URL is not valid.");
                }
            }
        }
        if (channels.countByUserId(userId) >= maxChannels) {
            throw new ConflictException("The limit of " + maxChannels + " channels is reached.");
        }
        return channels.save(new Channel(userId, type, value, true));
    }
}
