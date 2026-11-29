package com.zsigab.alerttool.service.ingest.fetcher;

/**
 * Answer of an HTTP GET. The body is null if the status is 304 (not modified). The body is the
 * UTF-8 text. The raw body and the content type are for the XML fetchers (they can be null).
 */
public record FeedResponse(int status, String body, String etag, String lastModified,
                           byte[] rawBody, String contentType) {

    public FeedResponse(int status, String body, String etag, String lastModified) {
        this(status, body, etag, lastModified, null, null);
    }

    public boolean notModified() {
        return status == 304;
    }
}
