package com.zsigab.alerttool.service.subscription;

import com.zsigab.alerttool.model.LocationMode;
import com.zsigab.alerttool.model.Severity;
import java.util.List;

/**
 * The data for a new subscription. {@code feedUrl} is only for alert types where the user gives the
 * URL (custom RSS). The location fields are only for types with location data.
 */
public record SubscriptionRequest(String name, String alertType, String feedUrl, List<String> keywords,
                                  Severity minSeverity, LocationMode locationMode, List<String> countryCodes,
                                  List<String> regionCodes, Double latitude, Double longitude, Double radiusKm,
                                  List<Long> channelIds) {
}
