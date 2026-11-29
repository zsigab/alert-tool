package com.zsigab.alerttool.service.ingest.fetcher;

import com.zsigab.alerttool.model.Source;
import java.net.URI;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * HTTP client for the sources. It sends a generic User-Agent and the conditional headers
 * (If-None-Match, If-Modified-Since).
 */
@Component
public class FeedHttpClient {

    private final RestClient client;
    private final long maxBodyBytes;

    public FeedHttpClient(@Value("${alerttool.ingest.user-agent:alert-tool/dev}") String userAgent,
                          @Value("${alerttool.ingest.max-body-bytes:5242880}") long maxBodyBytes) {
        this.maxBodyBytes = maxBodyBytes;
        java.net.http.HttpClient http = java.net.http.HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(java.net.http.HttpClient.Redirect.NORMAL)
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
        return client.get()
            .uri(URI.create(source.getUrl()))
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
