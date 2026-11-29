package com.zsigab.alerttool.subscription;

/** How a subscription filters by place. */
public enum LocationMode {
    /** No location filter. */
    NONE,
    /** The alert must have a country code or a region code from the subscription. */
    AREA,
    /** The alert point must be inside the radius around the center. */
    RADIUS
}
