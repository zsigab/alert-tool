package com.zsigab.alerttool.service.alerttype;

/**
 * What a user can set for an alert type. The UI uses this to show the right filters.
 *
 * @param location  the type has location data (location filter)
 * @param severity  the type has severity data (minimum severity filter)
 * @param keywords  the user can filter by keywords
 * @param userUrl   the user gives the feed URL
 */
public record Capabilities(boolean location, boolean severity, boolean keywords, boolean userUrl) {
}
