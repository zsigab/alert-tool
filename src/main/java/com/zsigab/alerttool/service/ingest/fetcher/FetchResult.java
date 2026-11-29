package com.zsigab.alerttool.service.ingest.fetcher;

import com.zsigab.alerttool.model.Alert;
import java.util.List;

/** Result of one fetch. */
public record FetchResult(boolean notModified, List<Alert> alerts, String etag, String lastModified) {

    public static FetchResult unchanged() {
        return new FetchResult(true, List.of(), null, null);
    }
}
