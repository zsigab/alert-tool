package com.zsigab.alerttool.alert;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SeverityTest {

    @ParameterizedTest
    @CsvSource({"Green,LOW", "Orange,HIGH", "Red,EXTREME", "GREEN,LOW", " red ,EXTREME"})
    void mapsGdacsLevel(String level, Severity expected) {
        assertThat(Severity.fromGdacsLevel(level)).isEqualTo(expected);
    }

    @Test
    void gdacsUnknownLevelGivesNull() {
        assertThat(Severity.fromGdacsLevel("Blue")).isNull();
        assertThat(Severity.fromGdacsLevel(null)).isNull();
    }

    @ParameterizedTest
    @CsvSource({"0.0,LOW", "2.5,LOW", "4.49,LOW", "4.5,MEDIUM", "5.99,MEDIUM", "6.0,HIGH",
        "6.99,HIGH", "7.0,EXTREME", "9.1,EXTREME", "-0.5,LOW"})
    void mapsMagnitudeBands(double magnitude, Severity expected) {
        assertThat(Severity.fromMagnitude(magnitude)).isEqualTo(expected);
    }

    @Test
    void noMagnitudeGivesNull() {
        assertThat(Severity.fromMagnitude(null)).isNull();
    }

    @ParameterizedTest
    @CsvSource({"Minor,LOW", "Moderate,MEDIUM", "Severe,HIGH", "Extreme,EXTREME"})
    void mapsNwsSeverity(String value, Severity expected) {
        assertThat(Severity.fromNws(value)).isEqualTo(expected);
    }

    @Test
    void nwsUnknownGivesNull() {
        assertThat(Severity.fromNws("Unknown")).isNull();
        assertThat(Severity.fromNws(null)).isNull();
    }

    @Test
    void scaleIsOrdered() {
        assertThat(Severity.LOW).isLessThan(Severity.MEDIUM);
        assertThat(Severity.HIGH).isLessThan(Severity.EXTREME);
    }
}
