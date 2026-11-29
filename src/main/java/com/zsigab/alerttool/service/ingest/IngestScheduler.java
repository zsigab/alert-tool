package com.zsigab.alerttool.service.ingest;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Starts the poll of the due sources at a fixed delay. Single instance only. */
@Component
@ConditionalOnProperty(name = "alerttool.ingest.enabled", havingValue = "true", matchIfMissing = true)
public class IngestScheduler {

    private final IngestService ingest;

    public IngestScheduler(IngestService ingest) {
        this.ingest = ingest;
    }

    @Scheduled(initialDelayString = "PT10S", fixedDelayString = "${alerttool.ingest.tick:PT30S}")
    public void tick() {
        ingest.pollDueSources();
    }
}
