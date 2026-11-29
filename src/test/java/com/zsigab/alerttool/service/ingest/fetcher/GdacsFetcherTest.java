package com.zsigab.alerttool.service.ingest.fetcher;

import static org.assertj.core.api.Assertions.assertThat;

import com.zsigab.alerttool.model.Alert;
import com.zsigab.alerttool.model.Severity;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class GdacsFetcherTest {

    private final GdacsFetcher fetcher = new GdacsFetcher();

    @Test
    void parsesAllItemsOfFixture() {
        List<Alert> alerts = fetcher.parse(Fixtures.read("gdacs.xml"));

        assertThat(alerts).hasSize(6);
        assertThat(alerts).extracting(Alert::getExternalId).doesNotHaveDuplicates();
    }

    @Test
    void readsEarthquakeWithPointSeverityAndCountry() {
        Alert quake = fetcher.parse(Fixtures.read("gdacs.xml")).get(0);

        assertThat(quake.getExternalId()).isEqualTo("EQ1579796:1749302");
        assertThat(quake.getTitle()).startsWith("Green earthquake (Magnitude 5.5M");
        assertThat(quake.getSeverity()).isEqualTo(Severity.LOW);
        assertThat(quake.getLatitude()).isEqualTo(-35.8894);
        assertThat(quake.getLongitude()).isEqualTo(178.3801);
        assertThat(quake.getPublishedAt()).isEqualTo(Instant.parse("2026-11-28T17:29:13Z"));
        assertThat(quake.getLink()).isEqualTo("http://www.gdacs.org/report.aspx?eventtype=EQ&eventid=1579796");
        assertThat(quake.getCountryCodes()).isEmpty();
    }

    @Test
    void readsIso3CountryCode() {
        Alert quake = fetcher.parse(Fixtures.read("gdacs.xml")).get(1);

        assertThat(quake.getCountryCodes()).containsExactly("RUS");
    }

    @Test
    void mapsOrangeToHigh() {
        List<Alert> alerts = fetcher.parse(Fixtures.read("gdacs.xml"));

        Alert drought = alerts.get(5);
        assertThat(drought.getExternalId()).isEqualTo("DR1027450:14");
        assertThat(drought.getSeverity()).isEqualTo(Severity.HIGH);
        assertThat(drought.getCountryCodes()).containsExactly("BDI");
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

        List<Alert> alerts = fetcher.parse(xml.stripLeading());

        assertThat(alerts).extracting(Alert::getExternalId).containsExactly("EQ1:10", "EQ1:11");
        assertThat(alerts).extracting(Alert::getSeverity).containsExactly(Severity.LOW, Severity.HIGH);
    }

    @Test
    void usesGuidAloneWithoutEpisodeId() {
        String xml = """
            <?xml version="1.0"?>
            <rss version="2.0" xmlns:gdacs="http://www.gdacs.org"><channel><title>t</title>
            <item><title>Green flood</title><guid isPermaLink="false">FL9</guid>
              <gdacs:alertlevel>Green</gdacs:alertlevel></item>
            </channel></rss>""";

        assertThat(fetcher.parse(xml.stripLeading())).extracting(Alert::getExternalId).containsExactly("FL9");
    }

    @Test
    void toleratesByteOrderMark() {
        assertThat(fetcher.parse("﻿" + Fixtures.read("gdacs.xml"))).hasSize(6);
    }
}
