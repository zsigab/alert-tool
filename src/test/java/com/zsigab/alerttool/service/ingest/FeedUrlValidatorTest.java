package com.zsigab.alerttool.service.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetAddress;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class FeedUrlValidatorTest {

    private final FeedUrlValidator validator = new FeedUrlValidator(false);

    @Test
    void acceptsAPublicAddress() {
        assertThat(validator.validate(" https://93.184.216.34/feed.xml ")).isEqualTo("https://93.184.216.34/feed.xml");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "http://127.0.0.1/feed", "http://localhost/feed", "http://10.0.0.5/feed", "http://192.168.1.1/feed",
        "http://172.16.0.1/feed", "http://169.254.169.254/latest/meta-data", "http://0.0.0.0/feed",
        "http://100.64.0.1/feed", "http://[::1]/feed", "http://[fd00::1]/feed", "http://[fe80::1]/feed",
        "http://198.18.0.1/feed", "http://198.19.255.255/feed", "http://192.0.0.8/feed", "http://240.0.0.1/feed",
        "http://255.255.255.255/feed", "http://[64:ff9b::a9fe:a9fe]/", "http://[64:ff9b::7f00:1]/",
        "http://[2002:a9fe:a9fe::1]/", "http://[::127.0.0.1]/", "http://[::a9fe:a9fe]/",
        "http://[::ffff:169.254.169.254]/", "http://[64:ff9b:1::1]/"})
    void rejectsLocalAndPrivateAddresses(String url) {
        assertThatThrownBy(() -> validator.validate(url)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "ftp://93.184.216.34/feed", "file:///etc/passwd", "93.184.216.34/feed", "https://user:pw@93.184.216.34/feed",
        "https:///feed", "not a url", "", " "})
    void rejectsOtherSchemesAndBadUrls(String url) {
        assertThatThrownBy(() -> validator.validate(url)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsNullAndTooLongUrls() {
        assertThatThrownBy(() -> validator.validate(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> validator.validate("https://93.184.216.34/" + "a".repeat(2000)))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void allowsPrivateHostsIfConfigured() {
        assertThat(new FeedUrlValidator(true).validate("http://localhost:8080/feed"))
            .isEqualTo("http://localhost:8080/feed");
    }

    @Test
    void classifiesAddresses() throws Exception {
        assertThat(FeedUrlValidator.isPrivate(InetAddress.getByName("8.8.8.8"))).isFalse();
        assertThat(FeedUrlValidator.isPrivate(InetAddress.getByName("100.128.0.1"))).isFalse();
        assertThat(FeedUrlValidator.isPrivate(InetAddress.getByName("100.127.255.255"))).isTrue();
        assertThat(FeedUrlValidator.isPrivate(InetAddress.getByName("2606:4700:4700::1111"))).isFalse();
    }

    @Test
    void acceptsEmbeddedPublicIpv4Addresses() throws Exception {
        assertThat(FeedUrlValidator.isPrivate(InetAddress.getByName("64:ff9b::808:808"))).isFalse();
        assertThat(FeedUrlValidator.isPrivate(InetAddress.getByName("2002:808:808::1"))).isFalse();
    }

    @Test
    void normalizesSchemeHostDefaultPortAndFragment() {
        FeedUrlValidator open = new FeedUrlValidator(true);

        assertThat(open.validate("HTTPS://Example.COM/Feed?A=B#top")).isEqualTo("https://example.com/Feed?A=B");
        assertThat(open.validate("http://example.com:80/feed")).isEqualTo("http://example.com/feed");
        assertThat(open.validate("https://example.com:443/feed")).isEqualTo("https://example.com/feed");
        assertThat(open.validate("https://example.com:8443/feed")).isEqualTo("https://example.com:8443/feed");
        assertThat(open.validate("https://example.com:80/feed")).isEqualTo("https://example.com:80/feed");
        assertThat(open.validate("http://[::1]:80/feed")).isEqualTo("http://[::1]/feed");
    }
}
