package com.zsigab.alerttool.service.notification;

import com.zsigab.alerttool.model.Alert;
import com.zsigab.alerttool.model.Channel;
import com.zsigab.alerttool.model.ChannelType;
import java.net.URI;
import java.time.Duration;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Sends an alert to a Slack incoming webhook. The URL must be inside the allowed prefix
 * (same scheme, host and port, and the path starts with the prefix path; default {@code https://hooks.slack.com/}), so a user cannot make the server call any address.
 * The sender does not follow redirects. Error messages never contain the URL, because it is a secret.
 */
@Component
public class SlackWebhookSender implements NotificationSender {

    private final String allowedPrefix;
    private final RestClient client;

    public SlackWebhookSender(
        @Value("${alerttool.notification.slack.allowed-url-prefix:https://hooks.slack.com/}") String allowedPrefix,
        @Value("${alerttool.ingest.user-agent:alert-tool/dev}") String userAgent) {
        this.allowedPrefix = allowedPrefix;
        java.net.http.HttpClient http = java.net.http.HttpClient.newBuilder()
            .version(java.net.http.HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(java.net.http.HttpClient.Redirect.NEVER)
            .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(15));
        this.client = RestClient.builder()
            .requestFactory(factory)
            .defaultHeader("User-Agent", userAgent)
            .build();
    }

    @Override
    public ChannelType channelType() {
        return ChannelType.SLACK;
    }

    /**
     * True if the URL is a valid webhook URL inside the allowed prefix. The check parses both texts
     * as URIs. Scheme, host and port must be equal. The path must start with the path of the prefix.
     * A path with a "." or ".." segment is not allowed.
     * A URL with user info is not allowed.
     */
    public boolean isAllowedUrl(String url) {
        if (url == null) {
            return false;
        }
        try {
            URI uri = URI.create(url);
            URI prefix = URI.create(allowedPrefix);
            if (uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawFragment() != null) {
                return false;
            }
            if (uri.getScheme() == null || !uri.getScheme().equalsIgnoreCase(prefix.getScheme())
                || !uri.getHost().equalsIgnoreCase(prefix.getHost())
                || effectivePort(uri) != effectivePort(prefix)) {
                return false;
            }
            String path = uri.getPath() == null ? "" : uri.getPath();
            String prefixPath = prefix.getPath() == null ? "" : prefix.getPath();
            return path.startsWith(prefixPath) && !hasDotSegment(uri.getRawPath());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** True if the raw path has a "." or ".." segment, also in percent-encoded form (for example %2e%2e). */
    private static boolean hasDotSegment(String rawPath) {
        if (rawPath == null) {
            return false;
        }
        for (String segment : rawPath.split("/", -1)) {
            String decoded = segment.replaceAll("(?i)%2e", ".");
            if (decoded.equals(".") || decoded.equals("..")) {
                return true;
            }
        }
        return false;
    }

    private static int effectivePort(URI uri) {
        if (uri.getPort() != -1) {
            return uri.getPort();
        }
        return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
    }

    @Override
    public void send(Channel channel, Alert alert) {
        String url = channel.getTarget();
        if (!isAllowedUrl(url)) {
            throw new NotificationException("The Slack webhook URL is not allowed.", false);
        }
        Map<String, String> payload = Map.of("text", text(alert));
        try {
            int status = client.post()
                .uri(URI.create(url))
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .exchange((request, response) -> response.getStatusCode().value());
            if (status >= 200 && status < 300) {
                return;
            }
            // 408, 429 and 5xx can work on a new try. Other 4xx codes (for example 404) cannot.
            boolean retryable = status == 408 || status == 429 || status >= 500;
            throw new NotificationException("Slack answered with HTTP " + status + ".", retryable);
        } catch (RestClientException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            throw new NotificationException("Slack request failed: " + cause.getClass().getSimpleName(), true);
        }
    }

    /** The message in Slack mrkdwn. Slack needs the three characters &amp;, &lt; and &gt; as entities. */
    static String text(Alert alert) {
        StringBuilder text = new StringBuilder("*").append(escape(AlertText.oneLine(alert.getTitle()))).append('*');
        if (alert.getSeverity() != null) {
            text.append("\nSeverity: ").append(alert.getSeverity());
        }
        if (alert.getSummary() != null && !alert.getSummary().isBlank()) {
            text.append('\n').append(escape(alert.getSummary().trim()));
        }
        if (alert.getLink() != null && !alert.getLink().isBlank()) {
            text.append('\n').append(escape(alert.getLink().trim()));
        }
        return text.toString();
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
