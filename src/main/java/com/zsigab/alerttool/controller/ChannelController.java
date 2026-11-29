package com.zsigab.alerttool.controller;

import com.zsigab.alerttool.model.Channel;
import com.zsigab.alerttool.model.ChannelType;
import com.zsigab.alerttool.service.notification.ChannelService;
import com.zsigab.alerttool.service.user.CurrentUser;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The channels of the logged-in user. */
@RestController
public class ChannelController {

    /** The request to make a channel. The target is an email address or a Slack webhook URL. */
    public record ChannelRequest(ChannelType type, String target) {
    }

    /** The request to turn a channel on or off. */
    public record EnabledRequest(Boolean enabled) {
    }

    /**
     * A channel in the API. A Slack webhook URL is a secret, so the API shows only
     * {@code https://<host>/...}. An email address is shown in full.
     */
    public record ChannelView(long id, ChannelType type, String target, boolean enabled) {
        static ChannelView of(Channel c) {
            return new ChannelView(c.getId(), c.getType(), display(c), c.isEnabled());
        }

        private static String display(Channel c) {
            if (c.getType() == ChannelType.EMAIL) {
                return c.getTarget();
            }
            try {
                URI uri = URI.create(c.getTarget());
                return uri.getScheme() + "://" + uri.getHost() + "/...";
            } catch (RuntimeException e) {
                return "...";
            }
        }
    }

    private final ChannelService channels;

    public ChannelController(ChannelService channels) {
        this.channels = channels;
    }

    @GetMapping("/api/channels")
    public List<ChannelView> list(Authentication authentication) {
        return channels.list(CurrentUser.id(authentication)).stream().map(ChannelView::of).toList();
    }

    @PostMapping("/api/channels")
    @ResponseStatus(HttpStatus.CREATED)
    public ChannelView create(Authentication authentication, @RequestBody ChannelRequest request) {
        return ChannelView.of(channels.create(CurrentUser.id(authentication), request.type(), request.target()));
    }

    @PatchMapping("/api/channels/{id}")
    public ChannelView setEnabled(Authentication authentication, @PathVariable long id,
                                  @RequestBody EnabledRequest request) {
        if (request.enabled() == null) {
            throw new IllegalArgumentException("The field enabled is needed.");
        }
        return ChannelView.of(channels.setEnabled(CurrentUser.id(authentication), id, request.enabled()));
    }

    @DeleteMapping("/api/channels/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(Authentication authentication, @PathVariable long id) {
        channels.delete(CurrentUser.id(authentication), id);
    }
}
