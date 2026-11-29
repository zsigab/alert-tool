package com.zsigab.alerttool.controller;

import com.zsigab.alerttool.service.subscription.SubscriptionRequest;
import com.zsigab.alerttool.service.subscription.SubscriptionService;
import com.zsigab.alerttool.service.subscription.SubscriptionView;
import com.zsigab.alerttool.service.user.CurrentUser;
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

/** The subscriptions of the logged-in user. A custom RSS subscription holds the feed URL. */
@RestController
public class SubscriptionController {

    private final SubscriptionService subscriptions;

    public SubscriptionController(SubscriptionService subscriptions) {
        this.subscriptions = subscriptions;
    }

    @GetMapping("/api/subscriptions")
    public List<SubscriptionView> list(Authentication authentication) {
        return subscriptions.list(CurrentUser.id(authentication));
    }

    @PostMapping("/api/subscriptions")
    @ResponseStatus(HttpStatus.CREATED)
    public SubscriptionView create(Authentication authentication, @RequestBody SubscriptionRequest request) {
        return subscriptions.create(CurrentUser.id(authentication), request);
    }

    @PatchMapping("/api/subscriptions/{id}")
    public SubscriptionView setEnabled(Authentication authentication, @PathVariable long id,
                                       @RequestBody ChannelController.EnabledRequest request) {
        if (request.enabled() == null) {
            throw new IllegalArgumentException("The field enabled is needed.");
        }
        return subscriptions.setEnabled(CurrentUser.id(authentication), id, request.enabled());
    }

    @DeleteMapping("/api/subscriptions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(Authentication authentication, @PathVariable long id) {
        subscriptions.delete(CurrentUser.id(authentication), id);
    }
}
