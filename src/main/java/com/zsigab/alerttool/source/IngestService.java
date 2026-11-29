package com.zsigab.alerttool.source;

import com.zsigab.alerttool.alert.AlertBus;
import com.zsigab.alerttool.alert.AlertStore;
import com.zsigab.alerttool.alert.AlertStored;
import com.zsigab.alerttool.alert.NormalizedAlert;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Polls the due sources: fetch, normalize, store, publish. One failed source does not stop the others. */
@Service
public class IngestService {

    private static final Logger LOG = LoggerFactory.getLogger(IngestService.class);
    private static final int MAX_STATUS_LENGTH = 300;

    private final SourceRepository sources;
    private final AlertStore store;
    private final AlertBus bus;
    private final FeedHttpClient http;
    private final Map<SourceKind, SourceFetcher> fetchers = new EnumMap<>(SourceKind.class);
    private final Clock clock;

    @Autowired
    public IngestService(SourceRepository sources, AlertStore store, AlertBus bus,
                         FeedHttpClient http, List<SourceFetcher> fetcherList) {
        this(sources, store, bus, http, fetcherList, Clock.systemUTC());
    }

    IngestService(SourceRepository sources, AlertStore store, AlertBus bus,
                  FeedHttpClient http, List<SourceFetcher> fetcherList, Clock clock) {
        this.sources = sources;
        this.store = store;
        this.bus = bus;
        this.http = http;
        this.clock = clock;
        fetcherList.forEach(f -> fetchers.put(f.kind(), f));
    }

    /** Polls each enabled source that is due. Returns the number of new alerts. */
    public int pollDueSources() {
        Instant now = clock.instant();
        int created = 0;
        for (Source source : sources.findEnabled()) {
            if (source.isDue(now)) {
                created += poll(source);
            }
        }
        return created;
    }

    /** Polls one source now. Saves the status. Returns the number of new alerts. */
    public int poll(Source source) {
        Instant now = clock.instant();
        SourceFetcher fetcher = fetchers.get(source.kind());
        try {
            if (fetcher == null) {
                throw new IllegalStateException("No fetcher for kind " + source.kind());
            }
            FetchResult result = fetcher.fetch(source, http);
            if (result.notModified()) {
                sources.saveStatus(source.id(), now, "NOT_MODIFIED", null, null);
                return 0;
            }
            int created = 0;
            for (NormalizedAlert alert : result.alerts()) {
                OptionalLong id = store.insert(source.id(), source.alertType(), alert, now);
                if (id.isPresent()) {
                    created++;
                    bus.publish(new AlertStored(id.getAsLong(), source.id(), source.alertType()));
                }
            }
            sources.saveStatus(source.id(), now, "OK: " + created + " new of " + result.alerts().size(),
                result.etag(), result.lastModified());
            return created;
        } catch (RuntimeException e) {
            LOG.warn("Poll of source {} ({}) failed: {}", source.id(), source.url(), e.toString());
            String message = "ERROR: " + e.getMessage();
            if (message.length() > MAX_STATUS_LENGTH) {
                message = message.substring(0, MAX_STATUS_LENGTH);
            }
            sources.saveStatus(source.id(), now, message, null, null);
            return 0;
        }
    }
}
