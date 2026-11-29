package com.zsigab.alerttool.service.subscription;

import com.zsigab.alerttool.model.Alert;
import com.zsigab.alerttool.model.LocationMode;
import com.zsigab.alerttool.model.Subscription;
import java.util.List;
import java.util.Locale;

/**
 * The rules that decide if an alert matches a subscription. The class has no database access.
 * All rules must be true.
 * <ol>
 *   <li>The subscription is enabled.</li>
 *   <li>The alert type is the same. If the subscription has a source, the source is the same.</li>
 *   <li>Start time: the alert is published at or after the creation of the subscription.</li>
 *   <li>Severity: the alert severity is at least the minimum. An alert without severity does not
 *       match a subscription that has a minimum.</li>
 *   <li>Location: see {@link LocationMode}. An alert without a point does not match a radius
 *       subscription.</li>
 *   <li>Keywords: no keywords means all alerts. Otherwise, one keyword must be in the title or the
 *       summary (any keyword, ignore case, text part).</li>
 * </ol>
 */
public final class MatchRules {

    private static final double EARTH_RADIUS_KM = 6371.0088;

    private MatchRules() {
    }

    public static boolean matches(Subscription sub, Alert alert) {
        return sub.isEnabled()
            && matchesTypeAndSource(sub, alert)
            && matchesStartTime(sub, alert)
            && matchesSeverity(sub, alert)
            && matchesLocation(sub, alert)
            && matchesKeywords(sub, alert);
    }

    static boolean matchesTypeAndSource(Subscription sub, Alert alert) {
        return sub.getAlertType().equals(alert.getAlertType())
            && (sub.getSourceId() == null || sub.getSourceId().equals(alert.getSourceId()));
    }

    static boolean matchesStartTime(Subscription sub, Alert alert) {
        return !alert.getPublishedAt().isBefore(sub.getCreatedAt());
    }

    static boolean matchesSeverity(Subscription sub, Alert alert) {
        if (sub.getMinSeverity() == null) {
            return true;
        }
        return alert.getSeverity() != null && alert.getSeverity().compareTo(sub.getMinSeverity()) >= 0;
    }

    static boolean matchesLocation(Subscription sub, Alert alert) {
        return switch (sub.getLocationMode()) {
            case NONE -> true;
            case AREA -> containsAny(alert.getCountryCodes(), sub.getCountryCodes())
                || containsAny(alert.getRegionCodes(), sub.getRegionCodes());
            case RADIUS -> alert.getLatitude() != null && alert.getLongitude() != null
                && distanceKm(sub.getCenterLatitude(), sub.getCenterLongitude(), alert.getLatitude(), alert.getLongitude())
                    <= sub.getRadiusKm();
        };
    }

    static boolean matchesKeywords(Subscription sub, Alert alert) {
        if (sub.getKeywords().isEmpty()) {
            return true;
        }
        String text = ((alert.getTitle() == null ? "" : alert.getTitle()) + "\n"
            + (alert.getSummary() == null ? "" : alert.getSummary())).toLowerCase(Locale.ROOT);
        return sub.getKeywords().stream().anyMatch(text::contains);
    }

    private static boolean containsAny(List<String> alertCodes, List<String> wanted) {
        // The subscription codes are in upper case. The alert codes can have any case.
        return alertCodes.stream().anyMatch(code -> wanted.contains(code.trim().toUpperCase(Locale.ROOT)));
    }

    /** Great-circle distance (haversine) in kilometers. */
    static double distanceKm(double lat1, double lon1, double lat2, double lon2) {
        double p1 = Math.toRadians(lat1);
        double p2 = Math.toRadians(lat2);
        double dp = p2 - p1;
        double dl = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2)
            + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 2 * EARTH_RADIUS_KM * Math.asin(Math.min(1.0, Math.sqrt(a)));
    }
}
