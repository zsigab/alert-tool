package com.zsigab.alerttool.source;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zsigab.alerttool.alert.NormalizedAlert;
import com.zsigab.alerttool.alert.Severity;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class UsgsFetcherTest {

    private final UsgsFetcher fetcher = new UsgsFetcher();

    @Test
    void parsesFixtureAndMapsSeverityByMagnitude() {
        List<NormalizedAlert> alerts = fetcher.parse(Fixtures.read("usgs.json"));

        assertThat(alerts).hasSize(4);
        // The fixture has the magnitudes 6.7, 4.4, 3.8, and 2.45.
        assertThat(alerts).extracting(NormalizedAlert::severity)
            .containsExactly(Severity.HIGH, Severity.LOW, Severity.LOW, Severity.LOW);
    }

    @Test
    void readsPointTimeAndLink() {
        NormalizedAlert last = fetcher.parse(Fixtures.read("usgs.json")).get(3);

        assertThat(last.externalId()).isEqualTo("ci41582480");
        assertThat(last.title()).isEqualTo("M 2.5 - 6 km WSW of Manhattan Beach, CA");
        assertThat(last.longitude()).isEqualTo(-118.46867);
        assertThat(last.latitude()).isEqualTo(33.85367);
        assertThat(last.publishedAt()).isEqualTo(Instant.ofEpochMilli(1795946036640L));
        assertThat(last.link()).isEqualTo("https://earthquake.usgs.gov/earthquakes/eventpage/ci41582480");
        assertThat(last.summary()).contains("Manhattan Beach");
    }

    @Test
    void skipsFeatureWithoutId() {
        String json = """
            {"features":[{"properties":{"title":"x","time":1,"mag":5.0},"geometry":null}]}""";

        assertThat(fetcher.parse(json)).isEmpty();
    }

    @Test
    void featureWithoutGeometryHasNoPoint() {
        String json = """
            {"features":[{"id":"a1","properties":{"title":"x","time":1000,"mag":null},"geometry":null}]}""";

        NormalizedAlert alert = fetcher.parse(json).get(0);

        assertThat(alert.latitude()).isNull();
        assertThat(alert.severity()).isNull();
    }

    @Test
    void rejectsBodyWithoutFeatures() {
        assertThatThrownBy(() -> fetcher.parse("{}")).isInstanceOf(IllegalArgumentException.class);
    }
}
