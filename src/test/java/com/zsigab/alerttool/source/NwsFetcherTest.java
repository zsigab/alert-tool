package com.zsigab.alerttool.source;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zsigab.alerttool.alert.NormalizedAlert;
import com.zsigab.alerttool.alert.Severity;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class NwsFetcherTest {

    private final NwsFetcher fetcher = new NwsFetcher();

    @Test
    void parsesFixtureAndMapsSeverity() {
        List<NormalizedAlert> alerts = fetcher.parse(Fixtures.read("nws.json"));

        assertThat(alerts).hasSize(3);
        assertThat(alerts).extracting(NormalizedAlert::severity)
            .containsExactly(Severity.LOW, Severity.MEDIUM, Severity.HIGH);
    }

    @Test
    void readsCodesTimeAndText() {
        NormalizedAlert minor = fetcher.parse(Fixtures.read("nws.json")).get(0);

        assertThat(minor.externalId()).startsWith("urn:oid:2.49.0.1.840.0.");
        assertThat(minor.title()).startsWith("Small Craft Advisory issued November 29");
        assertThat(minor.regionCodes()).containsExactly("PZZ576", "US-PZ");
        assertThat(minor.countryCodes()).containsExactly("USA");
        assertThat(minor.publishedAt()).isEqualTo(Instant.parse("2026-11-29T10:14:00Z"));
        assertThat(minor.link()).startsWith("https://api.weather.gov/alerts/");
        assertThat(minor.latitude()).isNull();
        // Line breaks in the description become spaces.
        assertThat(minor.summary()).startsWith("* WHAT...Southwest winds").doesNotContain("\n");
    }

    @Test
    void readsSeveralZoneCodes() {
        NormalizedAlert severe = fetcher.parse(Fixtures.read("nws.json")).get(2);

        assertThat(severe.regionCodes()).containsExactly("PZZ350", "PZZ370", "US-PZ");
    }

    @Test
    void addsStateCodesWithoutDuplicates() {
        String json = """
            {"features":[
              {"properties":{"id":"a","event":"Flood Watch","severity":"Moderate",
                "geocode":{"UGC":["TXC001","TXC003","OKC005"]}}}
            ]}""";

        assertThat(fetcher.parse(json).get(0).regionCodes())
            .containsExactly("TXC001", "TXC003", "OKC005", "US-TX", "US-OK");
    }

    @Test
    void mapsExtremeAndUnknown() {
        String json = """
            {"features":[
              {"properties":{"id":"a","event":"Tornado Warning","severity":"Extreme","sent":"2026-11-29T01:00:00-06:00"}},
              {"properties":{"id":"b","event":"Statement","severity":"Unknown","sent":"2026-11-29T01:00:00-06:00"}}
            ]}""";

        List<NormalizedAlert> alerts = fetcher.parse(json);

        assertThat(alerts.get(0).severity()).isEqualTo(Severity.EXTREME);
        assertThat(alerts.get(0).title()).isEqualTo("Tornado Warning");
        assertThat(alerts.get(1).severity()).isNull();
    }

    @Test
    void rejectsBodyWithoutFeatures() {
        assertThatThrownBy(() -> fetcher.parse("{\"title\":\"x\"}")).isInstanceOf(IllegalArgumentException.class);
    }
}
