package com.zsigab.alerttool.alert;

import java.time.Instant;
import java.util.List;

/** A saved alert, as the matcher reads it. Latitude and longitude are null if the alert has no point. */
public record AlertView(
    long id,
    long sourceId,
    String alertType,
    String title,
    String summary,
    Severity severity,
    Instant publishedAt,
    Double latitude,
    Double longitude,
    List<String> countryCodes,
    List<String> regionCodes) {

    public AlertView {
        countryCodes = countryCodes == null ? List.of() : List.copyOf(countryCodes);
        regionCodes = regionCodes == null ? List.of() : List.copyOf(regionCodes);
    }
}
