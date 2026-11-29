# Subscriptions and matching (M3)

## Table
Migration `V3__subscription.sql` adds the table `subscription` (see `docs/plan.md`). The table has no foreign key to `app_user` (M5) and no table `subscription_channel` (M4, needs `channel`). These come with those milestones. The data access uses Spring Data JPA, as in M2. `Subscription` is a JPA entity. Hibernate Spatial maps `center` to a JTS `Point`.

## Matching
`SubscriptionMatcher.findMatches(alertId)` gives the subscriptions that match a saved alert. M4 uses it to write `delivery` rows. M3 does not write them.

1. `SubscriptionRepository.findCandidates` is a coarse SQL filter (native query, because it uses `ST_DWithin`). It has two forms: one for an alert with a point and one for an alert without a point. So no query parameter is null. It checks enabled, alert type, source, start time, and severity. It checks the radius with 1 % extra distance (PostGIS uses the spheroid, Java uses a sphere).
2. `MatchRules` makes the final decision in Java. All rules must be true.

| Rule | Decision |
|---|---|
| Enabled | A disabled subscription never matches. |
| Type and source | The alert type is the same. A subscription with a source (custom RSS) matches only that source. |
| Start time | `alert.published_at >= subscription.created_at`. |
| Severity | The alert severity is at least `min_severity`. An alert without severity does not match a subscription with a minimum. No minimum matches all. |
| Location `NONE` | Matches all. |
| Location `AREA` | A country code or a region code of the alert is in the subscription lists. Ignore case. An alert without codes does not match. |
| Location `RADIUS` | The alert point is at most `radius_km` from the center (haversine, sphere radius 6371.0088 km). An alert without a point does not match. |
| Keywords | No keywords matches all. Otherwise, any keyword must be in the title or the summary. Ignore case. Text part, not whole word. |

The SQL check and the Java check agree, except for a point at the edge of the radius. There, Java decides.

## Input checks
The `Subscription` constructor rejects an `AREA` subscription without codes, and a `RADIUS` subscription without a valid center or a positive radius. It saves country and region codes in upper case and keywords in lower case. `SubscriptionService` (M5) rejects a location filter or severity filter for an alert type that does not support it (see `Capabilities`). See `docs/security-api.md`.
