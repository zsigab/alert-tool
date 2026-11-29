package com.zsigab.alerttool.service.subscription;

import com.zsigab.alerttool.model.LocationMode;
import com.zsigab.alerttool.model.Severity;
import java.time.Instant;
import java.util.List;

/** A subscription as the API shows it. {@code feedUrl} is set only for custom RSS. */
public record SubscriptionView(long id, String name, String alertType, String feedUrl, List<String> keywords,
                               Severity minSeverity, LocationMode locationMode, List<String> countryCodes,
                               List<String> regionCodes, Double latitude, Double longitude, Double radiusKm,
                               boolean enabled, Instant createdAt, List<Long> channelIds) {
}
