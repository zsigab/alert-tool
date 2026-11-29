package com.zsigab.alerttool.service.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zsigab.alerttool.model.Alert;
import com.zsigab.alerttool.model.LocationMode;
import com.zsigab.alerttool.model.Severity;
import com.zsigab.alerttool.model.Subscription;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class MatchRulesTest {

    private static final Instant CREATED = Instant.parse("2026-01-10T12:00:00Z");

    private static Subscription sub(List<String> keywords, Severity min, LocationMode mode,
                                    List<String> countries, List<String> regions,
                                    Double lat, Double lon, Double radius) {
        return new Subscription(7, "test", "NATURAL_DISASTER", null, keywords, min, mode,
            countries, regions, lat, lon, radius, true, CREATED);
    }

    private static Subscription plain() {
        return sub(List.of(), null, LocationMode.NONE, List.of(), List.of(), null, null, null);
    }

    private static Alert alert(String title, String summary, Severity severity, Instant published,
                                   Double lat, Double lon, List<String> countries, List<String> regions) {
        return saved(3, "NATURAL_DISASTER",
            new Alert("e", title, summary, null, severity, published, lat, lon, countries, regions));
    }

    /** Sets the fields that the ingest service sets before it saves an alert. */
    private static Alert saved(long sourceId, String alertType, Alert alert) {
        alert.assignSource(sourceId, alertType, alert.getPublishedAt());
        return alert;
    }

    private static Alert basic() {
        return alert("Earthquake in Chile", "Strong shaking", Severity.HIGH, CREATED.plusSeconds(60),
            null, null, List.of(), List.of());
    }

    // --- type, source, enabled ---

    @Test
    void plainSubscriptionMatchesAlertOfSameType() {
        assertThat(MatchRules.matches(plain(), basic())).isTrue();
    }

    @Test
    void otherAlertTypeDoesNotMatch() {
        Alert news = saved(3, "NEWS", new Alert("e", "t", "s", null, null, CREATED.plusSeconds(1), null, null, List.of(), List.of()));
        assertThat(MatchRules.matches(plain(), news)).isFalse();
    }

    @Test
    void sourceSubscriptionMatchesOnlyItsSource() {
        Subscription s = new Subscription(7, "rss", "NATURAL_DISASTER", 3L, List.of(), null,
            LocationMode.NONE, List.of(), List.of(), null, null, null, true, CREATED);
        Alert other = saved(4, "NATURAL_DISASTER", new Alert("e", "t", "s", null, null, CREATED.plusSeconds(1), null, null, List.of(), List.of()));
        assertThat(MatchRules.matches(s, basic())).isTrue();
        assertThat(MatchRules.matches(s, other)).isFalse();
    }

    @Test
    void disabledSubscriptionDoesNotMatch() {
        Subscription s = new Subscription(7, "off", "NATURAL_DISASTER", null, List.of(), null,
            LocationMode.NONE, List.of(), List.of(), null, null, null, false, CREATED);
        assertThat(MatchRules.matches(s, basic())).isFalse();
    }

    // --- start time ---

    @Test
    void alertPublishedBeforeSubscriptionDoesNotMatch() {
        Alert old = alert("t", "s", Severity.HIGH, CREATED.minusSeconds(1), null, null, List.of(), List.of());
        assertThat(MatchRules.matches(plain(), old)).isFalse();
    }

    @Test
    void alertPublishedAtTheSameInstantMatches() {
        Alert same = alert("t", "s", Severity.HIGH, CREATED, null, null, List.of(), List.of());
        assertThat(MatchRules.matches(plain(), same)).isTrue();
    }

    // --- severity ---

    @Test
    void severityAtOrAboveMinimumMatches() {
        Subscription s = sub(List.of(), Severity.HIGH, LocationMode.NONE, List.of(), List.of(), null, null, null);
        assertThat(MatchRules.matchesSeverity(s, withSeverity(Severity.HIGH))).isTrue();
        assertThat(MatchRules.matchesSeverity(s, withSeverity(Severity.EXTREME))).isTrue();
    }

    @Test
    void severityBelowMinimumDoesNotMatch() {
        Subscription s = sub(List.of(), Severity.HIGH, LocationMode.NONE, List.of(), List.of(), null, null, null);
        assertThat(MatchRules.matchesSeverity(s, withSeverity(Severity.MEDIUM))).isFalse();
        assertThat(MatchRules.matchesSeverity(s, withSeverity(Severity.LOW))).isFalse();
    }

    @Test
    void alertWithoutSeverityDoesNotMatchAMinimum() {
        Subscription s = sub(List.of(), Severity.LOW, LocationMode.NONE, List.of(), List.of(), null, null, null);
        assertThat(MatchRules.matchesSeverity(s, withSeverity(null))).isFalse();
    }

    @Test
    void noMinimumMatchesEverySeverityAndNone() {
        assertThat(MatchRules.matchesSeverity(plain(), withSeverity(null))).isTrue();
        assertThat(MatchRules.matchesSeverity(plain(), withSeverity(Severity.LOW))).isTrue();
    }

    private static Alert withSeverity(Severity severity) {
        return alert("t", "s", severity, CREATED.plusSeconds(1), null, null, List.of(), List.of());
    }

    // --- keywords ---

    @Test
    void noKeywordsMatchesAll() {
        assertThat(MatchRules.matchesKeywords(plain(), basic())).isTrue();
    }

    @Test
    void keywordInTitleMatchesIgnoringCase() {
        Subscription s = sub(List.of("EARTHQUAKE"), null, LocationMode.NONE, List.of(), List.of(), null, null, null);
        assertThat(MatchRules.matchesKeywords(s, basic())).isTrue();
    }

    @Test
    void keywordInSummaryMatches() {
        Subscription s = sub(List.of("shaking"), null, LocationMode.NONE, List.of(), List.of(), null, null, null);
        assertThat(MatchRules.matchesKeywords(s, basic())).isTrue();
    }

    @Test
    void oneOfManyKeywordsIsEnough() {
        Subscription s = sub(List.of("flood", "chile"), null, LocationMode.NONE, List.of(), List.of(), null, null, null);
        assertThat(MatchRules.matchesKeywords(s, basic())).isTrue();
    }

    @Test
    void noKeywordFoundDoesNotMatch() {
        Subscription s = sub(List.of("flood", "volcano"), null, LocationMode.NONE, List.of(), List.of(), null, null, null);
        assertThat(MatchRules.matchesKeywords(s, basic())).isFalse();
    }

    @Test
    void nullSummaryIsSafe() {
        Subscription s = sub(List.of("flood"), null, LocationMode.NONE, List.of(), List.of(), null, null, null);
        Alert a = alert("Flood warning", null, null, CREATED.plusSeconds(1), null, null, List.of(), List.of());
        assertThat(MatchRules.matchesKeywords(s, a)).isTrue();
    }

    @Test
    void blankKeywordsAreDropped() {
        Subscription s = sub(List.of(" ", ""), null, LocationMode.NONE, List.of(), List.of(), null, null, null);
        assertThat(s.getKeywords()).isEmpty();
        assertThat(MatchRules.matchesKeywords(s, basic())).isTrue();
    }

    // --- location: area ---

    private static Subscription area(List<String> countries, List<String> regions) {
        return sub(List.of(), null, LocationMode.AREA, countries, regions, null, null, null);
    }

    @Test
    void areaMatchesCountryCodeIgnoringCase() {
        Alert a = alert("t", "s", null, CREATED.plusSeconds(1), null, null, List.of("chl"), List.of());
        assertThat(MatchRules.matchesLocation(area(List.of("CHL"), List.of()), a)).isTrue();
        assertThat(MatchRules.matchesLocation(area(List.of("chl"), List.of()), a)).isTrue();
    }

    @Test
    void areaMatchesRegionCode() {
        Alert a = alert("t", "s", null, CREATED.plusSeconds(1), null, null, List.of("USA"),
            List.of("TXC001", "US-TX"));
        assertThat(MatchRules.matchesLocation(area(List.of(), List.of("US-TX")), a)).isTrue();
    }

    @Test
    void areaDoesNotMatchOtherCodes() {
        Alert a = alert("t", "s", null, CREATED.plusSeconds(1), null, null, List.of("USA"), List.of("US-TX"));
        assertThat(MatchRules.matchesLocation(area(List.of("CHL"), List.of("US-CA")), a)).isFalse();
    }

    @Test
    void areaDoesNotMatchAlertWithoutCodes() {
        assertThat(MatchRules.matchesLocation(area(List.of("CHL"), List.of()), basic())).isFalse();
    }

    @Test
    void areaSubscriptionNeedsACode() {
        assertThatThrownBy(() -> area(List.of(), List.of())).isInstanceOf(IllegalArgumentException.class);
    }

    // --- location: radius ---

    private static Subscription radius(double km) {
        // Center: Santiago, Chile.
        return sub(List.of(), null, LocationMode.RADIUS, List.of(), List.of(), -33.45, -70.66, km);
    }

    private static Alert at(Double lat, Double lon) {
        return alert("t", "s", null, CREATED.plusSeconds(1), lat, lon, List.of(), List.of());
    }

    @Test
    void radiusMatchesPointInside() {
        // Valparaiso is about 100 km from Santiago.
        assertThat(MatchRules.matchesLocation(radius(150), at(-33.05, -71.62))).isTrue();
    }

    @Test
    void radiusDoesNotMatchPointOutside() {
        assertThat(MatchRules.matchesLocation(radius(50), at(-33.05, -71.62))).isFalse();
    }

    @Test
    void radiusMatchesTheCenterItself() {
        assertThat(MatchRules.matchesLocation(radius(1), at(-33.45, -70.66))).isTrue();
    }

    @Test
    void radiusDoesNotMatchAlertWithoutPoint() {
        assertThat(MatchRules.matchesLocation(radius(20000), at(null, null))).isFalse();
    }

    @Test
    void radiusWorksAcrossTheDateLine() {
        Subscription s = sub(List.of(), null, LocationMode.RADIUS, List.of(), List.of(), 0.0, 179.9, 100.0);
        assertThat(MatchRules.matchesLocation(s, at(0.0, -179.9))).isTrue();
    }

    @Test
    void distanceIsCorrectForKnownPoints() {
        // One degree of latitude is about 111.2 km.
        assertThat(MatchRules.distanceKm(0, 0, 1, 0)).isBetween(111.0, 111.4);
        // London to Paris is about 344 km.
        assertThat(MatchRules.distanceKm(51.5074, -0.1278, 48.8566, 2.3522)).isBetween(340.0, 348.0);
    }

    @Test
    void radiusSubscriptionNeedsCenterAndPositiveRadius() {
        assertThatThrownBy(() -> sub(List.of(), null, LocationMode.RADIUS, List.of(), List.of(), null, null, 10.0))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> sub(List.of(), null, LocationMode.RADIUS, List.of(), List.of(), 0.0, 0.0, 0.0))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> sub(List.of(), null, LocationMode.RADIUS, List.of(), List.of(), 91.0, 0.0, 5.0))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void noLocationFilterMatchesEverything() {
        assertThat(MatchRules.matchesLocation(plain(), basic())).isTrue();
    }

    // --- all rules together ---

    @Test
    void allRulesMustBeTrue() {
        Subscription s = sub(List.of("earthquake"), Severity.MEDIUM, LocationMode.AREA,
            List.of("CHL"), List.of(), null, null, null);
        Alert good = alert("Earthquake", "s", Severity.HIGH, CREATED.plusSeconds(5), null, null,
            List.of("CHL"), List.of());
        assertThat(MatchRules.matches(s, good)).isTrue();

        Alert lowSeverity = alert("Earthquake", "s", Severity.LOW, CREATED.plusSeconds(5), null, null,
            List.of("CHL"), List.of());
        Alert wrongCountry = alert("Earthquake", "s", Severity.HIGH, CREATED.plusSeconds(5), null, null,
            List.of("PER"), List.of());
        Alert wrongWord = alert("Flood", "s", Severity.HIGH, CREATED.plusSeconds(5), null, null,
            List.of("CHL"), List.of());
        assertThat(MatchRules.matches(s, lowSeverity)).isFalse();
        assertThat(MatchRules.matches(s, wrongCountry)).isFalse();
        assertThat(MatchRules.matches(s, wrongWord)).isFalse();
    }
}
