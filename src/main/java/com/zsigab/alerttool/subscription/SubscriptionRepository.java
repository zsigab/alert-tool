package com.zsigab.alerttool.subscription;

import com.zsigab.alerttool.alert.AlertView;
import com.zsigab.alerttool.alert.Severity;
import java.sql.Array;
import java.sql.Timestamp;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/** Reads and saves subscriptions. */
@Repository
public class SubscriptionRepository {

    private static final String COLUMNS = """
        id, user_id, name, alert_type, source_id, keywords, min_severity, location_mode,
        country_codes, region_codes, ST_Y(center::geometry) AS center_lat, ST_X(center::geometry) AS center_lon,
        radius_km, enabled, created_at
        """;

    /**
     * Coarse filter in SQL: enabled, type, source, start time and severity are exact.
     * The radius check has 1 % extra distance, because PostGIS measures on the spheroid and the
     * Java rule uses a sphere. {@link MatchRules} makes the final decision. The area check and
     * the keywords are in Java only.
     */
    private static final String CANDIDATES = """
        SELECT %s FROM subscription
         WHERE enabled
           AND alert_type = ?
           AND (source_id IS NULL OR source_id = ?)
           AND created_at <= ?
           AND (min_severity IS NULL OR (?::int IS NOT NULL AND ?::int >=
                CASE min_severity WHEN 'LOW' THEN 0 WHEN 'MEDIUM' THEN 1 WHEN 'HIGH' THEN 2 ELSE 3 END))
           AND (location_mode <> 'RADIUS' OR
                (?::float8 IS NOT NULL AND ?::float8 IS NOT NULL
                 AND ST_DWithin(center, ST_SetSRID(ST_MakePoint(?::float8, ?::float8), 4326)::geography,
                                radius_km * 1010)))
         ORDER BY id
        """.formatted(COLUMNS);

    private static final RowMapper<Subscription> MAPPER = (rs, n) -> {
        long sourceId = rs.getLong("source_id");
        Long source = rs.wasNull() ? null : sourceId;
        String severity = rs.getString("min_severity");
        double lat = rs.getDouble("center_lat");
        Double centerLat = rs.wasNull() ? null : lat;
        double lon = rs.getDouble("center_lon");
        Double centerLon = rs.wasNull() ? null : lon;
        double radius = rs.getDouble("radius_km");
        Double radiusKm = rs.wasNull() ? null : radius;
        return new Subscription(
            rs.getLong("id"),
            rs.getLong("user_id"),
            rs.getString("name"),
            rs.getString("alert_type"),
            source,
            toList(rs.getArray("keywords")),
            severity == null ? null : Severity.valueOf(severity),
            LocationMode.valueOf(rs.getString("location_mode")),
            toList(rs.getArray("country_codes")),
            toList(rs.getArray("region_codes")),
            centerLat, centerLon, radiusKm,
            rs.getBoolean("enabled"),
            rs.getTimestamp("created_at").toInstant());
    };

    private final JdbcTemplate jdbc;

    public SubscriptionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static List<String> toList(Array array) throws java.sql.SQLException {
        return array == null ? List.of() : Arrays.asList((String[]) array.getArray());
    }

    /** Saves a new subscription. Returns its ID. */
    public long insert(Subscription s) {
        Long id = jdbc.queryForObject("""
            INSERT INTO subscription (user_id, name, alert_type, source_id, keywords, min_severity,
                                      location_mode, country_codes, region_codes, center, radius_km,
                                      enabled, created_at)
            VALUES (?, ?, ?, ?, ?::text[], ?, ?, ?::text[], ?::text[],
                    CASE WHEN ?::float8 IS NULL THEN NULL
                         ELSE ST_SetSRID(ST_MakePoint(?::float8, ?::float8), 4326)::geography END,
                    ?, ?, ?)
            RETURNING id
            """, Long.class,
            s.userId(), s.name(), s.alertType(), s.sourceId(),
            s.keywords().toArray(new String[0]),
            s.minSeverity() == null ? null : s.minSeverity().name(),
            s.locationMode().name(),
            s.countryCodes().toArray(new String[0]),
            s.regionCodes().toArray(new String[0]),
            s.centerLongitude(), s.centerLongitude(), s.centerLatitude(),
            s.radiusKm(), s.enabled(), Timestamp.from(s.createdAt()));
        return id;
    }

    public Optional<Subscription> findById(long id) {
        return jdbc.query("SELECT " + COLUMNS + " FROM subscription WHERE id = ?", MAPPER, id)
            .stream().findFirst();
    }

    public List<Subscription> findByUser(long userId) {
        return jdbc.query("SELECT " + COLUMNS + " FROM subscription WHERE user_id = ? ORDER BY id",
            MAPPER, userId);
    }

    public void setEnabled(long id, boolean enabled) {
        jdbc.update("UPDATE subscription SET enabled = ? WHERE id = ?", enabled, id);
    }

    public void delete(long id) {
        jdbc.update("DELETE FROM subscription WHERE id = ?", id);
    }

    /** Gives the subscriptions that can match the alert. The caller must apply {@link MatchRules}. */
    List<Subscription> findCandidates(AlertView alert) {
        Integer severityRank = alert.severity() == null ? null : alert.severity().ordinal();
        return jdbc.query(CANDIDATES, MAPPER,
            alert.alertType(), alert.sourceId(), Timestamp.from(alert.publishedAt()),
            severityRank, severityRank,
            alert.longitude(), alert.latitude(), alert.longitude(), alert.latitude());
    }
}
