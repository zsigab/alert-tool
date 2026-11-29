package com.zsigab.alerttool.source;

import static org.assertj.core.api.Assertions.assertThat;

import com.zsigab.alerttool.alert.NormalizedAlert;
import com.zsigab.alerttool.alert.Severity;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class GdacsFetcherTest {

    private final GdacsFetcher fetcher = new GdacsFetcher();

    @Test
    void parsesAllItemsOfFixture() {
        List<NormalizedAlert> alerts = fetcher.parse(Fixtures.read("gdacs.xml"));

        assertThat(alerts).hasSize(6);
        assertThat(alerts).extracting(NormalizedAlert::externalId).doesNotHaveDuplicates();
    }

    @Test
    void readsEarthquakeWithPointSeverityAndCountry() {
        NormalizedAlert quake = fetcher.parse(Fixtures.read("gdacs.xml")).get(0);

        assertThat(quake.externalId()).isEqualTo("EQ1579796:1749302");
        assertThat(quake.title()).startsWith("Green earthquake (Magnitude 5.5M");
        assertThat(quake.severity()).isEqualTo(Severity.LOW);
        assertThat(quake.latitude()).isEqualTo(-35.8894);
        assertThat(quake.longitude()).isEqualTo(178.3801);
        assertThat(quake.publishedAt()).isEqualTo(Instant.parse("2026-11-28T17:29:13Z"));
        assertThat(quake.link()).isEqualTo("http://www.gdacs.org/report.aspx?eventtype=EQ&eventid=1579796");
        assertThat(quake.countryCodes()).isEmpty();
    }

    @Test
    void readsIso3CountryCode() {
        NormalizedAlert quake = fetcher.parse(Fixtures.read("gdacs.xml")).get(1);

        assertThat(quake.countryCodes()).containsExactly("RUS");
    }

    @Test
    void mapsOrangeToHigh() {
        List<NormalizedAlert> alerts = fetcher.parse(Fixtures.read("gdacs.xml"));

        NormalizedAlert drought = alerts.get(5);
        assertThat(drought.externalId()).isEqualTo("DR1027450:14");
        assertThat(drought.severity()).isEqualTo(Severity.HIGH);
        assertThat(drought.countryCodes()).containsExactly("BDI");
    }

    @Test
    void newEpisodeOfSameEventGivesNewExternalIdAndHigherSeverity() {
        String xml = """
            <?xml version="1.0"?>
            <rss version="2.0" xmlns:gdacs="http://www.gdacs.org"><channel><title>t</title>
            <item><title>Green earthquake</title><guid isPermaLink="false">EQ1</guid>
              <gdacs:alertlevel>Green</gdacs:alertlevel><gdacs:episodeid>10</gdacs:episodeid></item>
            <item><title>Orange earthquake</title><guid isPermaLink="false">EQ1</guid>
              <gdacs:alertlevel>Orange</gdacs:alertlevel><gdacs:episodeid>11</gdacs:episodeid></item>
            </channel></rss>""";

        List<NormalizedAlert> alerts = fetcher.parse(xml.stripLeading());

        assertThat(alerts).extracting(NormalizedAlert::externalId).containsExactly("EQ1:10", "EQ1:11");
        assertThat(alerts).extracting(NormalizedAlert::severity).containsExactly(Severity.LOW, Severity.HIGH);
    }

    @Test
    void usesGuidAloneWithoutEpisodeId() {
        String xml = """
            <?xml version="1.0"?>
            <rss version="2.0" xmlns:gdacs="http://www.gdacs.org"><channel><title>t</title>
            <item><title>Green flood</title><guid isPermaLink="false">FL9</guid>
              <gdacs:alertlevel>Green</gdacs:alertlevel></item>
            </channel></rss>""";

        assertThat(fetcher.parse(xml.stripLeading())).extracting(NormalizedAlert::externalId).containsExactly("FL9");
    }

    @Test
    void toleratesByteOrderMark() {
        assertThat(fetcher.parse("﻿" + Fixtures.read("gdacs.xml"))).hasSize(6);
    }
}
