package com.zsigab.alerttool.source;

import com.zsigab.alerttool.alert.NormalizedAlert;
import java.util.List;

/** Result of one fetch. */
public record FetchResult(boolean notModified, List<NormalizedAlert> alerts, String etag, String lastModified) {

    public static FetchResult unchanged() {
        return new FetchResult(true, List.of(), null, null);
    }
}
