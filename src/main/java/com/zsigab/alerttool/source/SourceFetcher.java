package com.zsigab.alerttool.source;

import com.zsigab.alerttool.alert.NormalizedAlert;
import java.util.List;

/** Turns the body of a source into normalized alerts. One implementation for each {@link SourceKind}. */
public interface SourceFetcher {

    SourceKind kind();

    /** Parses the body. Throws an exception if the body is not valid. */
    List<NormalizedAlert> parse(String body);

    /**
     * Parses the answer. The default uses the text body. The XML fetchers use the raw bytes, so
     * the charset of the HTTP header and of the XML declaration applies.
     */
    default List<NormalizedAlert> parse(FeedResponse response) {
        return parse(response.body());
    }

    /** Gets the source and parses the answer. Returns an empty result if the source did not change. */
    default FetchResult fetch(Source source, FeedHttpClient http) {
        FeedResponse response = http.get(source);
        if (response.notModified()) {
            return FetchResult.unchanged();
        }
        return new FetchResult(false, parse(response), response.etag(), response.lastModified());
    }
}
