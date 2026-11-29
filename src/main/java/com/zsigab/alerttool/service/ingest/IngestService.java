package com.zsigab.alerttool.service.ingest;

import com.zsigab.alerttool.model.Alert;
import com.zsigab.alerttool.model.Source;
import com.zsigab.alerttool.model.SourceKind;
import com.zsigab.alerttool.repository.AlertRepository;
import com.zsigab.alerttool.repository.SourceRepository;
import com.zsigab.alerttool.service.AlertBus;
import com.zsigab.alerttool.service.AlertStored;
import com.zsigab.alerttool.service.ingest.fetcher.FeedHttpClient;
import com.zsigab.alerttool.service.ingest.fetcher.FetchResult;
import com.zsigab.alerttool.service.ingest.fetcher.SourceFetcher;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Polls the due sources: fetch, normalize, store, publish. One failed source does not stop the
 * others. An alert that exists already (same source and external ID) is skipped. Only one
 * scheduler thread polls, so the check before the insert is safe. The unique key in the database
 * stays as the last guard.
 */
@Service
public class IngestService {

    private static final Logger LOG = LoggerFactory.getLogger(IngestService.class);
    private static final int MAX_STATUS_LENGTH = 300;

    private final SourceRepository sources;
    private final AlertRepository alerts;
    private final AlertBus bus;
    private final FeedHttpClient http;
    private final Map<SourceKind, SourceFetcher> fetchers = new EnumMap<>(SourceKind.class);
    private final Clock clock;

    @Autowired
    public IngestService(SourceRepository sources, AlertRepository alerts, AlertBus bus,
                         FeedHttpClient http, List<SourceFetcher> fetcherList) {
        this(sources, alerts, bus, http, fetcherList, Clock.systemUTC());
    }

    IngestService(SourceRepository sources, AlertRepository alerts, AlertBus bus,
                  FeedHttpClient http, List<SourceFetcher> fetcherList, Clock clock) {
        this.sources = sources;
        this.alerts = alerts;
        this.bus = bus;
        this.http = http;
        this.clock = clock;
        fetcherList.forEach(f -> fetchers.put(f.kind(), f));
    }

    /** Polls each pollable source that is due (see {@code SourceRepository.findPollable}). Returns the number of new alerts. */
    public int pollDueSources() {
        Instant now = clock.instant();
        int created = 0;
        for (Source source : sources.findPollable()) {
            if (source.isDue(now)) {
                created += poll(source);
            }
        }
        return created;
    }

    /** Polls one source now. Saves the status. Returns the number of new alerts. */
    public int poll(Source source) {
        Instant now = clock.instant();
        SourceFetcher fetcher = fetchers.get(source.getKind());
        try {
            if (fetcher == null) {
                throw new IllegalStateException("No fetcher for kind " + source.getKind());
            }
            FetchResult result = fetcher.fetch(source, http);
            if (result.notModified()) {
                sources.saveStatus(source.getId(), now, "NOT_MODIFIED", null, null);
                return 0;
            }
            int created = 0;
            for (Alert alert : result.alerts()) {
                if (alerts.existsBySourceIdAndExternalId(source.getId(), alert.getExternalId())) {
                    continue;
                }
                alert.assignSource(source.getId(), source.getAlertType(), now);
                Alert saved = alerts.save(alert);
                created++;
                bus.publish(new AlertStored(saved.getId(), source.getId(), source.getAlertType()));
            }
            sources.saveStatus(source.getId(), now, "OK: " + created + " new of " + result.alerts().size(),
                result.etag(), result.lastModified());
            return created;
        } catch (RuntimeException e) {
            LOG.warn("Poll of source {} ({}) failed: {}", source.getId(), source.getUrl(), e.toString());
            String message = "ERROR: " + e.getMessage();
            if (message.length() > MAX_STATUS_LENGTH) {
                message = message.substring(0, MAX_STATUS_LENGTH);
            }
            sources.saveStatus(source.getId(), now, message, null, null);
            return 0;
        }
    }
}
