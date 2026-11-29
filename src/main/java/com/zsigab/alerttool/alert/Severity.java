package com.zsigab.alerttool.alert;

/** One severity scale for all sources. The order is from low to high. */
public enum Severity {
    LOW, MEDIUM, HIGH, EXTREME;

    /** Maps a GDACS alert level (Green, Orange, Red). Returns null if the level is not known. */
    public static Severity fromGdacsLevel(String level) {
        if (level == null) {
            return null;
        }
        return switch (level.trim().toLowerCase()) {
            case "green" -> LOW;
            case "orange" -> HIGH;
            case "red" -> EXTREME;
            default -> null;
        };
    }

    /** Maps a USGS earthquake magnitude to a severity band. Returns null if there is no magnitude. */
    public static Severity fromMagnitude(Double magnitude) {
        if (magnitude == null) {
            return null;
        }
        if (magnitude >= 7.0) {
            return EXTREME;
        }
        if (magnitude >= 6.0) {
            return HIGH;
        }
        if (magnitude >= 4.5) {
            return MEDIUM;
        }
        return LOW;
    }

    /** Maps an NWS severity (Minor, Moderate, Severe, Extreme). Returns null for "Unknown" or no value. */
    public static Severity fromNws(String severity) {
        if (severity == null) {
            return null;
        }
        return switch (severity.trim().toLowerCase()) {
            case "minor" -> LOW;
            case "moderate" -> MEDIUM;
            case "severe" -> HIGH;
            case "extreme" -> EXTREME;
            default -> null;
        };
    }
}
