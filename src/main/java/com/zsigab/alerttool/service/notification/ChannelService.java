package com.zsigab.alerttool.service.notification;

import com.zsigab.alerttool.model.Channel;
import com.zsigab.alerttool.model.ChannelType;
import com.zsigab.alerttool.repository.ChannelRepository;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/** Makes channels for a user. It checks the target. The REST endpoints (M5) call it. */
@Service
public class ChannelService {

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s<>,;]+@[^@\\s<>,;]+\\.[^@\\s<>,;]+$");
    private static final int MAX_TARGET_LENGTH = 500;

    private final ChannelRepository channels;
    private final SlackWebhookSender slack;

    public ChannelService(ChannelRepository channels, SlackWebhookSender slack) {
        this.channels = channels;
        this.slack = slack;
    }

    /**
     * Saves a new enabled channel. Throws {@link IllegalArgumentException} if the email address or
     * the Slack webhook URL is not valid.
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
        return channels.save(new Channel(userId, type, value, true));
    }
}
