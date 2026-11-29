package com.zsigab.alerttool.subscription;

import com.zsigab.alerttool.alert.Severity;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * A row of the table {@code subscription}. {@code id} is 0 for a new subscription.
 * {@code sourceId} is set only for a custom RSS subscription. Country and region codes are
 * saved in upper case. Keywords are saved in lower case.
 */
public record Subscription(
    long id,
    long userId,
    String name,
    String alertType,
    Long sourceId,
    List<String> keywords,
    Severity minSeverity,
    LocationMode locationMode,
    List<String> countryCodes,
    List<String> regionCodes,
    Double centerLatitude,
    Double centerLongitude,
    Double radiusKm,
    boolean enabled,
    Instant createdAt) {

    public Subscription {
        keywords = normalize(keywords, false);
        countryCodes = normalize(countryCodes, true);
        regionCodes = normalize(regionCodes, true);
        locationMode = locationMode == null ? LocationMode.NONE : locationMode;
        if (locationMode == LocationMode.RADIUS) {
            if (centerLatitude == null || centerLongitude == null || radiusKm == null) {
                throw new IllegalArgumentException("A radius subscription needs a center and a radius.");
            }
            if (radiusKm <= 0) {
                throw new IllegalArgumentException("The radius must be more than 0.");
            }
            if (centerLatitude < -90 || centerLatitude > 90 || centerLongitude < -180 || centerLongitude > 180) {
                throw new IllegalArgumentException("The center is not a valid point.");
            }
        }
        if (locationMode == LocationMode.AREA && countryCodes.isEmpty() && regionCodes.isEmpty()) {
            throw new IllegalArgumentException("An area subscription needs a country code or a region code.");
        }
    }

    private static List<String> normalize(List<String> values, boolean upper) {
        if (values == null) {
            return List.of();
        }
        return values.stream()
            .filter(v -> v != null && !v.isBlank())
            .map(v -> upper ? v.trim().toUpperCase(Locale.ROOT) : v.trim().toLowerCase(Locale.ROOT))
            .distinct()
            .toList();
    }
}
