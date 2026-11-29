package com.zsigab.alerttool.alert;

import java.time.Instant;
import java.util.List;

/**
 * An item from a source, in the common format. Latitude and longitude are null if the source
 * gives no point. Country codes are ISO 3166-1 alpha-3. Region codes come from the source.
 */
public record NormalizedAlert(
    String externalId,
    String title,
    String summary,
    String link,
    Severity severity,
    Instant publishedAt,
    Double latitude,
    Double longitude,
    List<String> countryCodes,
    List<String> regionCodes) {

    public NormalizedAlert {
        countryCodes = countryCodes == null ? List.of() : List.copyOf(countryCodes);
        regionCodes = regionCodes == null ? List.of() : List.copyOf(regionCodes);
    }
}
