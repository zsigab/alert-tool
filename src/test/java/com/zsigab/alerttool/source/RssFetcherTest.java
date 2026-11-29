package com.zsigab.alerttool.source;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zsigab.alerttool.alert.NormalizedAlert;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Parser tests with saved feeds. They also confirm that Rome works with Spring Boot 4 (Jackson 3). */
class RssFetcherTest {

    private static final Instant NOW = Instant.parse("2026-11-29T12:00:00Z");
    private final RssFetcher fetcher = new RssFetcher(Clock.fixed(NOW, ZoneOffset.UTC));

    @ParameterizedTest
    @ValueSource(strings = {"bbc.xml", "guardian.xml", "aljazeera.xml", "npr.xml", "cnbc.xml",
        "marketwatch.xml", "yahoo.xml"})
    void parsesEachShippedFeed(String fixture) {
        List<NormalizedAlert> alerts = fetcher.parse(Fixtures.read(fixture));

        assertThat(alerts).hasSize(4);
        assertThat(alerts).allSatisfy(a -> {
            assertThat(a.externalId()).isNotBlank();
            assertThat(a.title()).isNotBlank();
            assertThat(a.link()).startsWith("http");
            assertThat(a.publishedAt()).isNotNull();
            assertThat(a.severity()).isNull();
            assertThat(a.latitude()).isNull();
        });
        assertThat(alerts).extracting(NormalizedAlert::externalId).doesNotHaveDuplicates();
    }

    @Test
    void readsBbcItemFields() {
        NormalizedAlert first = fetcher.parse(Fixtures.read("bbc.xml")).get(0);

        assertThat(first.link()).contains("bbc.co");
        assertThat(first.publishedAt()).isBefore(NOW.plusSeconds(86400)).isAfter(Instant.parse("2026-01-01T00:00:00Z"));
    }

    @Test
    void usesGuidAsExternalId() {
        NormalizedAlert first = fetcher.parse(Fixtures.read("yahoo.xml")).get(0);

        assertThat(first.externalId()).isEqualTo("1eb8d651-0ddb-3784-b3c6-aa21b3489ad2");
    }

    @Test
    void summaryHasNoHtml() {
        assertThat(fetcher.parse(Fixtures.read("guardian.xml")))
            .allSatisfy(a -> assertThat(a.summary() == null || !a.summary().contains("<")).isTrue());
    }

    @Test
    void usesLinkWhenGuidIsMissingAndFetchTimeWhenDateIsMissing() {
        String xml = """
            <?xml version="1.0"?><rss version="2.0"><channel><title>t</title><link>http://x</link>
            <description>d</description>
            <item><title>No guid</title><link>http://x/1</link></item>
            </channel></rss>""";

        NormalizedAlert alert = fetcher.parse(xml).get(0);

        assertThat(alert.externalId()).isEqualTo("http://x/1");
        assertThat(alert.publishedAt()).isEqualTo(NOW);
    }

    @Test
    void skipsItemWithoutTitle() {
        String xml = """
            <?xml version="1.0"?><rss version="2.0"><channel><title>t</title><link>http://x</link>
            <description>d</description>
            <item><link>http://x/1</link></item>
            <item><title>Ok</title><link>http://x/2</link></item>
            </channel></rss>""";

        assertThat(fetcher.parse(xml)).extracting(NormalizedAlert::title).containsExactly("Ok");
    }

    @Test
    void parsesAtomFeed() {
        String xml = """
            <?xml version="1.0"?><feed xmlns="http://www.w3.org/2005/Atom"><title>t</title>
            <id>urn:feed</id><updated>2026-11-29T10:00:00Z</updated>
            <entry><title>Entry</title><id>urn:entry:1</id><link href="http://x/e1"/>
            <updated>2026-11-29T09:00:00Z</updated><summary>Text</summary></entry></feed>""";

        NormalizedAlert alert = fetcher.parse(xml).get(0);

        assertThat(alert.externalId()).isEqualTo("urn:entry:1");
        assertThat(alert.link()).isEqualTo("http://x/e1");
        assertThat(alert.publishedAt()).isEqualTo(Instant.parse("2026-11-29T09:00:00Z"));
    }

    @Test
    void rejectsInvalidXml() {
        assertThatThrownBy(() -> fetcher.parse("not xml"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsDoctypeToBlockXxe() {
        String xml = "<?xml version=\"1.0\"?><!DOCTYPE rss [<!ENTITY x SYSTEM \"file:///etc/passwd\">]>"
            + "<rss version=\"2.0\"><channel><title>&x;</title></channel></rss>";

        assertThatThrownBy(() -> fetcher.parse(xml)).isInstanceOf(IllegalArgumentException.class);
    }
}
