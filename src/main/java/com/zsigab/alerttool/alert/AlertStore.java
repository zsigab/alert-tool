package com.zsigab.alerttool.alert;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Saves alerts in Postgres. A repeated item (same source and external ID) is ignored. */
@Repository
public class AlertStore {

    private static final String INSERT = """
        INSERT INTO alert (source_id, alert_type, external_id, title, summary, link, severity,
                           published_at, fetched_at, location, country_codes, region_codes)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?,
                ST_SetSRID(ST_MakePoint(?::float8, ?::float8), 4326)::geography, ?::text[], ?::text[])
        ON CONFLICT (source_id, external_id) DO NOTHING
        RETURNING id
        """;

    private final JdbcTemplate jdbc;

    public AlertStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Inserts the alert. Returns the new ID, or empty if the alert exists already. */
    public OptionalLong insert(long sourceId, String alertType, NormalizedAlert alert, Instant fetchedAt) {
        List<Long> ids = jdbc.query(INSERT, (rs, n) -> rs.getLong(1),
            sourceId,
            alertType,
            alert.externalId(),
            alert.title(),
            alert.summary(),
            alert.link(),
            alert.severity() == null ? null : alert.severity().name(),
            Timestamp.from(alert.publishedAt()),
            Timestamp.from(fetchedAt),
            alert.longitude(),
            alert.latitude(),
            alert.countryCodes().toArray(new String[0]),
            alert.regionCodes().toArray(new String[0]));
        return ids.isEmpty() ? OptionalLong.empty() : OptionalLong.of(ids.get(0));
    }

    /** Reads an alert for the matcher. */
    public Optional<AlertView> findById(long id) {
        return jdbc.query("""
            SELECT id, source_id, alert_type, title, summary, severity, published_at,
                   ST_Y(location::geometry) AS lat, ST_X(location::geometry) AS lon,
                   country_codes, region_codes
              FROM alert WHERE id = ?
            """, (rs, n) -> {
            String severity = rs.getString("severity");
            double lat = rs.getDouble("lat");
            Double latitude = rs.wasNull() ? null : lat;
            double lon = rs.getDouble("lon");
            Double longitude = rs.wasNull() ? null : lon;
            return new AlertView(
                rs.getLong("id"), rs.getLong("source_id"), rs.getString("alert_type"),
                rs.getString("title"), rs.getString("summary"),
                severity == null ? null : Severity.valueOf(severity),
                rs.getTimestamp("published_at").toInstant(), latitude, longitude,
                Arrays.asList((String[]) rs.getArray("country_codes").getArray()),
                Arrays.asList((String[]) rs.getArray("region_codes").getArray()));
        }, id).stream().findFirst();
    }
}
