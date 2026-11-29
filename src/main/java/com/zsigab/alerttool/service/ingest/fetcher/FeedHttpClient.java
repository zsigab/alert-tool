package com.zsigab.alerttool.service.ingest.fetcher;

import com.zsigab.alerttool.model.Source;
import com.zsigab.alerttool.service.ingest.FeedUrlValidator;
import java.net.URI;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * HTTP client for the sources. It sends a generic User-Agent and the conditional headers
 * (If-None-Match, If-Modified-Since). The client follows redirects by hand (at most 5). For a
 * source of a user (owner set), it checks the host with {@link FeedUrlValidator} before the first
 * request and before each redirect. So a redirect to a private address is refused.
 *
 * <p>Limit: the validator looks up the host name, and the JDK {@code HttpClient} looks it up again
 * to connect. The JDK has no way to connect to the address that the validator checked. The two
 * calls give the same address only while the JVM DNS cache holds the entry. The application sets
 * {@code networkaddress.cache.ttl} to 30 seconds at start-up (see {@code AlertToolApplication}). A
 * host with a very short DNS TTL that changes between the two lookups, after the cache entry
 * expires, is not covered. Use a network rule (egress filter) to cover this case too.
 */
@Component
public class FeedHttpClient {

    private final RestClient client;
    private static final int MAX_REDIRECTS = 5;

    private final long maxBodyBytes;
    private final FeedUrlValidator validator;

    FeedHttpClient(String userAgent, long maxBodyBytes) {
        this(userAgent, maxBodyBytes, new FeedUrlValidator(true));
    }

    @Autowired
    public FeedHttpClient(@Value("${alerttool.ingest.user-agent:alert-tool/dev}") String userAgent,
                          @Value("${alerttool.ingest.max-body-bytes:5242880}") long maxBodyBytes,
                          FeedUrlValidator validator) {
        this.validator = validator;
        this.maxBodyBytes = maxBodyBytes;
        java.net.http.HttpClient http = java.net.http.HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(java.net.http.HttpClient.Redirect.NEVER)
            .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(30));
        this.client = RestClient.builder()
            .requestFactory(factory)
            .defaultHeader(HttpHeaders.USER_AGENT, userAgent)
            .build();
    }

    /** Gets the URL of the source. A status of 400 or more gives an {@link IllegalStateException}. */
    public FeedResponse get(Source source) {
        URI uri = URI.create(source.getUrl());
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            if (source.getOwnerId() != null) {
                validator.validate(uri.toString());
            }
            Object result = getOnce(source, uri);
            if (result instanceof FeedResponse response) {
                return response;
            }
            URI target = uri.resolve((String) result);
            String scheme = target.getScheme();
            if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
                throw new IllegalStateException("Redirect to a URL that is not http or https");
            }
            uri = target;
        }
        throw new IllegalStateException("Too many redirects");
    }

    /** Gives a {@link FeedResponse}, or the Location header (a String) for a redirect. */
    private Object getOnce(Source source, URI uri) {
        return client.get()
            .uri(uri)
            .headers(h -> {
                if (source.getEtag() != null) {
                    h.set(HttpHeaders.IF_NONE_MATCH, source.getEtag());
                }
                if (source.getLastModified() != null) {
                    h.set(HttpHeaders.IF_MODIFIED_SINCE, source.getLastModified());
                }
            })
            .exchange((request, response) -> {
                int status = response.getStatusCode().value();
                if (status == 304) {
                    return new FeedResponse(304, null, source.getEtag(), source.getLastModified());
                }
                if (status >= 300 && status < 400) {
                    String location = response.getHeaders().getFirst(HttpHeaders.LOCATION);
                    if (location != null && status != 304 && status != 300) {
                        return location;
                    }
                    throw new IllegalStateException("HTTP " + status);
                }
                if (status >= 400) {
                    throw new IllegalStateException("HTTP " + status);
                }
                byte[] raw = response.getBody().readNBytes((int) Math.min(maxBodyBytes + 1, Integer.MAX_VALUE - 8));
                if (raw.length > maxBodyBytes) {
                    throw new IllegalStateException("Body is larger than " + maxBodyBytes + " bytes");
                }
                String body = new String(raw, java.nio.charset.StandardCharsets.UTF_8);
                return new FeedResponse(status, body,
                    response.getHeaders().getFirst(HttpHeaders.ETAG),
                    response.getHeaders().getFirst(HttpHeaders.LAST_MODIFIED),
                    raw, response.getHeaders().getFirst(HttpHeaders.CONTENT_TYPE));
            });
    }
}
