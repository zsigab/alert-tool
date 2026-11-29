package com.zsigab.alerttool.controller;

import com.zsigab.alerttool.model.AppUser;
import com.zsigab.alerttool.model.Delivery;
import com.zsigab.alerttool.model.DeliveryStatus;
import com.zsigab.alerttool.model.Role;
import com.zsigab.alerttool.model.Source;
import com.zsigab.alerttool.repository.AppUserRepository;
import com.zsigab.alerttool.repository.ChannelRepository;
import com.zsigab.alerttool.repository.DeliveryRepository;
import com.zsigab.alerttool.repository.SourceRepository;
import com.zsigab.alerttool.repository.SubscriptionRepository;
import com.zsigab.alerttool.service.NotFoundException;
import com.zsigab.alerttool.service.subscription.SubscriptionService;
import com.zsigab.alerttool.service.subscription.SubscriptionView;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The admin endpoints. {@code SecurityConfig} allows only the role {@code ADMIN}. */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private static final int DEFAULT_LIMIT = 50;
    private static final int MAX_LIMIT = 200;

    /** Counts for the dashboard. */
    public record Summary(long users, long subscriptions, long channels, long sources, long enabledSources,
                          Map<DeliveryStatus, Long> deliveries) {
    }

    /** A user in the admin view. It has no password data. */
    public record UserView(long id, String email, Role role, String authProvider, Instant createdAt,
                           long subscriptions) {
    }

    /** A source with its poll status. */
    public record SourceView(long id, String alertType, String kind, String name, String url, Long ownerId,
                             boolean enabled, int pollIntervalSeconds, Instant lastPolledAt, String lastStatus) {
        static SourceView of(Source s) {
            return new SourceView(s.getId(), s.getAlertType(), s.getKind().name(), s.getName(), s.getUrl(),
                s.getOwnerId(), s.isEnabled(), s.getPollIntervalSeconds(), s.getLastPolledAt(), s.getLastStatus());
        }
    }

    /** A delivery with its error text. The error text holds no secret (see docs/notification.md). */
    public record DeliveryView(long id, long subscriptionId, long alertId, long channelId, DeliveryStatus status,
                               int attempts, Instant nextAttemptAt, String lastError, Instant sentAt) {
        static DeliveryView of(Delivery d) {
            return new DeliveryView(d.getId(), d.getSubscriptionId(), d.getAlertId(), d.getChannelId(),
                d.getStatus(), d.getAttempts(), d.getNextAttemptAt(), d.getLastError(), d.getSentAt());
        }
    }

    private final AppUserRepository users;
    private final SubscriptionRepository subscriptions;
    private final ChannelRepository channels;
    private final SourceRepository sources;
    private final DeliveryRepository deliveries;
    private final SubscriptionService subscriptionService;

    public AdminController(AppUserRepository users, SubscriptionRepository subscriptions,
                           ChannelRepository channels, SourceRepository sources, DeliveryRepository deliveries,
                           SubscriptionService subscriptionService) {
        this.users = users;
        this.subscriptions = subscriptions;
        this.channels = channels;
        this.sources = sources;
        this.deliveries = deliveries;
        this.subscriptionService = subscriptionService;
    }

    @GetMapping("/summary")
    public Summary summary() {
        Map<DeliveryStatus, Long> byStatus = new EnumMap<>(DeliveryStatus.class);
        for (DeliveryStatus status : DeliveryStatus.values()) {
            byStatus.put(status, deliveries.countByStatus(status));
        }
        List<Source> all = sources.findAllByOrderByIdAsc();
        return new Summary(users.count(), subscriptions.count(), channels.count(), all.size(),
            all.stream().filter(Source::isEnabled).count(), byStatus);
    }

    @GetMapping("/users")
    public List<UserView> users() {
        return users.findAllByOrderByIdAsc().stream().map(u -> new UserView(u.getId(), u.getEmail(), u.getRole(),
            u.getAuthProvider().name(), u.getCreatedAt(), subscriptions.countByUserId(u.getId()))).toList();
    }

    @GetMapping("/users/{id}/subscriptions")
    public List<SubscriptionView> userSubscriptions(@PathVariable long id) {
        AppUser user = users.findById(id).orElseThrow(() -> new NotFoundException("The user does not exist."));
        return subscriptionService.list(user.getId());
    }

    @GetMapping("/sources")
    public List<SourceView> sources() {
        return sources.findAllByOrderByIdAsc().stream().map(SourceView::of).toList();
    }

    @PatchMapping("/sources/{id}")
    public SourceView setSourceEnabled(@PathVariable long id, @RequestBody ChannelController.EnabledRequest request) {
        if (request.enabled() == null) {
            throw new IllegalArgumentException("The field enabled is needed.");
        }
        if (sources.setEnabled(id, request.enabled()) == 0) {
            throw new NotFoundException("The source does not exist.");
        }
        return sources.findById(id).map(SourceView::of)
            .orElseThrow(() -> new NotFoundException("The source does not exist."));
    }

    /** The newest deliveries. Use {@code status=FAILED} to see the failed ones. */
    @GetMapping("/deliveries")
    public List<DeliveryView> deliveries(@RequestParam(required = false) DeliveryStatus status,
                                         @RequestParam(defaultValue = "" + DEFAULT_LIMIT) int limit) {
        PageRequest page = PageRequest.of(0, Math.max(1, Math.min(limit, MAX_LIMIT)), Sort.by(Sort.Direction.DESC, "id"));
        List<Delivery> rows = status == null ? deliveries.findAll(page).getContent()
            : deliveries.findByStatusOrderByIdDesc(status, page);
        return rows.stream().map(DeliveryView::of).toList();
    }
}
