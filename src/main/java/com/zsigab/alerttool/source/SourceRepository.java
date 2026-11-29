package com.zsigab.alerttool.source;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/** Reads sources and saves their poll status. */
@Repository
public class SourceRepository {

    private static final String COLUMNS = """
        id, alert_type, kind, name, url, owner_id, enabled, poll_interval_seconds,
        last_polled_at, last_status, etag, last_modified
        """;

    private static final RowMapper<Source> MAPPER = (rs, n) -> {
        Timestamp polled = rs.getTimestamp("last_polled_at");
        long owner = rs.getLong("owner_id");
        return new Source(
            rs.getLong("id"),
            rs.getString("alert_type"),
            SourceKind.valueOf(rs.getString("kind")),
            rs.getString("name"),
            rs.getString("url"),
            rs.wasNull() ? null : owner,
            rs.getBoolean("enabled"),
            rs.getInt("poll_interval_seconds"),
            polled == null ? null : polled.toInstant(),
            rs.getString("last_status"),
            rs.getString("etag"),
            rs.getString("last_modified"));
    };

    private final JdbcTemplate jdbc;

    public SourceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Source> findEnabled() {
        return jdbc.query("SELECT " + COLUMNS + " FROM source WHERE enabled ORDER BY id", MAPPER);
    }

    public Optional<Source> findById(long id) {
        return jdbc.query("SELECT " + COLUMNS + " FROM source WHERE id = ?", MAPPER, id).stream().findFirst();
    }

    /**
     * Saves the result of a poll. The ETag and Last-Modified values stay as they are if the new
     * values are null.
     */
    public void saveStatus(long id, Instant polledAt, String status, String etag, String lastModified) {
        jdbc.update("""
            UPDATE source
               SET last_polled_at = ?, last_status = ?,
                   etag = COALESCE(?, etag), last_modified = COALESCE(?, last_modified)
             WHERE id = ?
            """, Timestamp.from(polledAt), status, etag, lastModified, id);
    }
}
