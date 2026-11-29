package com.zsigab.alerttool.service.subscription;

import com.zsigab.alerttool.model.Channel;
import com.zsigab.alerttool.model.LocationMode;
import com.zsigab.alerttool.model.Source;
import com.zsigab.alerttool.model.SourceKind;
import com.zsigab.alerttool.model.Subscription;
import com.zsigab.alerttool.repository.ChannelRepository;
import com.zsigab.alerttool.repository.SourceRepository;
import com.zsigab.alerttool.repository.SubscriptionRepository;
import com.zsigab.alerttool.service.ConflictException;
import com.zsigab.alerttool.service.NotFoundException;
import com.zsigab.alerttool.service.alerttype.AlertTypeDefinition;
import com.zsigab.alerttool.service.alerttype.Capabilities;
import com.zsigab.alerttool.service.ingest.FeedUrlValidator;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Makes, lists, changes and deletes the subscriptions of a user. It checks the request against the
 * capabilities of the alert type. A custom RSS subscription makes a source for the feed URL, or
 * uses the source of the same URL (one fetch for all users). Each method that takes a user ID
 * works only on the objects of this user. Another user's object gives {@link NotFoundException}.
 */
@Service
public class SubscriptionService {

    private static final int MAX_NAME_LENGTH = 100;
    private static final int MAX_KEYWORDS = 20;
    private static final int MAX_KEYWORD_LENGTH = 100;
    private static final int MAX_CODES = 50;
    private static final int MAX_CODE_LENGTH = 20;
    private static final int MAX_CHANNELS_PER_SUBSCRIPTION = 10;
    private static final int CUSTOM_POLL_INTERVAL_SECONDS = 300;

    private final SubscriptionRepository subscriptions;
    private final ChannelRepository channels;
    private final SourceRepository sources;
    private final Map<String, AlertTypeDefinition> types;
    private final FeedUrlValidator urlValidator;
    private final TransactionTemplate tx;
    private final int maxSubscriptions;
    private final int maxSources;
    private final Clock clock;

    @Autowired
    public SubscriptionService(SubscriptionRepository subscriptions, ChannelRepository channels,
                               SourceRepository sources, List<AlertTypeDefinition> typeList,
                               FeedUrlValidator urlValidator, TransactionTemplate tx,
                               @Value("${alerttool.limits.max-subscriptions:50}") int maxSubscriptions,
                               @Value("${alerttool.limits.max-sources:10}") int maxSources) {
        this(subscriptions, channels, sources, typeList, urlValidator, tx, maxSubscriptions, maxSources,
            Clock.systemUTC());
    }

    SubscriptionService(SubscriptionRepository subscriptions, ChannelRepository channels,
                        SourceRepository sources, List<AlertTypeDefinition> typeList,
                        FeedUrlValidator urlValidator, TransactionTemplate tx, int maxSubscriptions, int maxSources,
                        Clock clock) {
        this.subscriptions = subscriptions;
        this.channels = channels;
        this.sources = sources;
        this.types = typeList.stream().collect(Collectors.toMap(AlertTypeDefinition::key, Function.identity()));
        this.urlValidator = urlValidator;
        this.tx = tx;
        this.maxSubscriptions = maxSubscriptions;
        this.maxSources = maxSources;
        this.clock = clock;
    }

    /**
     * Saves a new enabled subscription. Throws {@link IllegalArgumentException} if the request is not
     * valid, and {@link ConflictException} if the feed URL belongs to a shipped source.
     */
    public SubscriptionView create(long userId, SubscriptionRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("The request is empty.");
        }
        String name = request.name() == null ? "" : request.name().trim();
        if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("The name needs 1 to " + MAX_NAME_LENGTH + " characters.");
        }
        AlertTypeDefinition type = request.alertType() == null ? null : types.get(request.alertType());
        if (type == null) {
            throw new IllegalArgumentException("The alert type is not known.");
        }
        Capabilities caps = type.capabilities();
        LocationMode mode = request.locationMode() == null ? LocationMode.NONE : request.locationMode();
        if (!caps.location() && (mode != LocationMode.NONE || hasValues(request.countryCodes())
            || hasValues(request.regionCodes()) || request.latitude() != null || request.longitude() != null
            || request.radiusKm() != null)) {
            throw new IllegalArgumentException("This alert type has no location filter.");
        }
        if (!caps.severity() && request.minSeverity() != null) {
            throw new IllegalArgumentException("This alert type has no severity filter.");
        }
        if (!caps.keywords() && hasValues(request.keywords())) {
            throw new IllegalArgumentException("This alert type has no keyword filter.");
        }
        checkList(request.keywords(), MAX_KEYWORDS, MAX_KEYWORD_LENGTH, "keywords");
        checkList(request.countryCodes(), MAX_CODES, MAX_CODE_LENGTH, "country codes");
        checkList(request.regionCodes(), MAX_CODES, MAX_CODE_LENGTH, "region codes");
        List<Long> channelIds = checkChannels(userId, request.channelIds());
        if (subscriptions.countByUserId(userId) >= maxSubscriptions) {
            throw new ConflictException("The limit of " + maxSubscriptions + " subscriptions is reached.");
        }
        String feedUrl = null;
        if (caps.userUrl()) {
            feedUrl = urlValidator.validate(request.feedUrl());
        } else if (request.feedUrl() != null && !request.feedUrl().isBlank()) {
            throw new IllegalArgumentException("This alert type does not take a feed URL.");
        }
        String url = feedUrl;
        // The source and the subscription are saved in one transaction. A failure leaves no source.
        Supplier<Subscription> save = () -> tx.execute(status -> {
            Long sourceId = url == null ? null : findOrCreateSource(userId, type.key(), url).getId();
            Subscription s = subscriptions.save(new Subscription(userId, name, type.key(), sourceId,
                request.keywords(), request.minSeverity(), mode, request.countryCodes(), request.regionCodes(),
                request.latitude(), request.longitude(), request.radiusKm(), true, Instant.now(clock)));
            for (long channelId : channelIds) {
                channels.link(s.getId(), channelId);
            }
            return s;
        });
        Subscription saved;
        try {
            saved = save.get();
        } catch (DataIntegrityViolationException e) {
            if (url == null) {
                throw e;
            }
            // Two users made the same new source at the same time. The second try finds it.
            saved = save.get();
        }
        return view(saved, feedUrl, channelIds);
    }

    public List<SubscriptionView> list(long userId) {
        return subscriptions.findByUserIdOrderByIdAsc(userId).stream().map(this::view).toList();
    }

    public SubscriptionView setEnabled(long userId, long id, boolean enabled) {
        Subscription s = own(userId, id);
        s.setEnabled(enabled);
        return view(subscriptions.save(s));
    }

    /**
     * Deletes the subscription. A custom source without other subscriptions is deleted too. If other
     * users still use the source and the deleting user was the owner without other subscription on it,
     * the source goes to the remaining subscriber with the smallest user ID (the rule of migration V6).
     * The transaction locks the source row first, so a parallel create of the same feed waits.
     */
    public void delete(long userId, long id) {
        Subscription s = own(userId, id);
        tx.executeWithoutResult(status -> {
            Long sourceId = s.getSourceId();
            Source source = sourceId == null ? null : sources.findByIdForUpdate(sourceId).orElse(null);
            subscriptions.delete(s);
            subscriptions.flush();
            if (source == null || source.getOwnerId() == null) {
                return;
            }
            if (!subscriptions.existsBySourceId(sourceId)) {
                sources.delete(source);
            } else if (source.getOwnerId() == userId && !subscriptions.existsBySourceIdAndUserId(sourceId, userId)) {
                sources.setOwner(sourceId, subscriptions.findMinUserIdBySourceId(sourceId));
            }
        });
    }

    private Subscription own(long userId, long id) {
        return subscriptions.findById(id).filter(s -> s.getUserId() == userId)
            .orElseThrow(() -> new NotFoundException("The subscription does not exist."));
    }

    private SubscriptionView view(Subscription s) {
        String feedUrl = s.getSourceId() == null ? null
            : sources.findById(s.getSourceId()).map(Source::getUrl).orElse(null);
        return view(s, feedUrl, channels.findIdsBySubscriptionId(s.getId()));
    }

    private static SubscriptionView view(Subscription s, String feedUrl, List<Long> channelIds) {
        return new SubscriptionView(s.getId(), s.getName(), s.getAlertType(), feedUrl, s.getKeywords(),
            s.getMinSeverity(), s.getLocationMode(), s.getCountryCodes(), s.getRegionCodes(),
            s.getCenterLatitude(), s.getCenterLongitude(), s.getRadiusKm(), s.isEnabled(), s.getCreatedAt(),
            channelIds);
    }

    private List<Long> checkChannels(long userId, List<Long> ids) {
        if (ids == null || ids.isEmpty() || ids.size() > MAX_CHANNELS_PER_SUBSCRIPTION) {
            throw new IllegalArgumentException("Choose 1 to " + MAX_CHANNELS_PER_SUBSCRIPTION + " channels.");
        }
        List<Long> distinct = ids.stream().filter(java.util.Objects::nonNull).distinct().toList();
        Set<Long> owned = new HashSet<>();
        for (Channel c : channels.findByUserIdOrderByIdAsc(userId)) {
            owned.add(c.getId());
        }
        if (distinct.size() != ids.size() || !owned.containsAll(distinct)) {
            throw new IllegalArgumentException("A channel does not exist.");
        }
        return distinct;
    }

    private Source findOrCreateSource(long userId, String alertType, String url) {
        // The lock stops a parallel delete of the last subscription from removing the source.
        Source existing = sources.findByUrlForUpdate(url).orElse(null);
        if (existing == null) {
            if (sources.countByOwnerId(userId) >= maxSources) {
                throw new ConflictException("The limit of " + maxSources + " custom feeds is reached.");
            }
            existing = sources.saveAndFlush(
                new Source(alertType, SourceKind.RSS, url, url, CUSTOM_POLL_INTERVAL_SECONDS, userId));
        }
        if (!existing.getAlertType().equals(alertType) || existing.getKind() != SourceKind.RSS) {
            throw new ConflictException("This URL is already used by a shipped source.");
        }
        if (!existing.isEnabled()) {
            throw new ConflictException("An admin turned off this feed.");
        }
        return existing;
    }

    private static boolean hasValues(List<?> values) {
        return values != null && values.stream().anyMatch(v -> v != null && !v.toString().isBlank());
    }

    private static void checkList(List<String> values, int maxSize, int maxLength, String what) {
        if (values == null) {
            return;
        }
        if (values.size() > maxSize || values.stream().anyMatch(v -> v != null && v.length() > maxLength)) {
            throw new IllegalArgumentException("Too many " + what + ", or one is too long.");
        }
    }
}
