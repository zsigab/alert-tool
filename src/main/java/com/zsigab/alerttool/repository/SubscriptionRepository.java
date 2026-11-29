package com.zsigab.alerttool.repository;

import com.zsigab.alerttool.model.Alert;
import com.zsigab.alerttool.model.Subscription;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Reads and saves subscriptions. {@link #findCandidates} is a coarse filter in SQL: enabled, type,
 * source, start time and severity are exact. The radius check has 1 % extra distance, because
 * PostGIS measures on the spheroid and the Java rule uses a sphere. {@code MatchRules} makes the
 * final decision. The area check and the keywords are in Java only.
 */
public interface SubscriptionRepository extends JpaRepository<Subscription, Long> {

    /** The common filter. The severity rank is -1 if the alert has no severity. */
    String CANDIDATE_FILTER = """
        SELECT * FROM subscription
         WHERE enabled
           AND alert_type = :alertType
           AND (source_id IS NULL OR source_id = :sourceId)
           AND created_at <= :publishedAt
           AND (min_severity IS NULL OR :severityRank >=
                CASE min_severity WHEN 'LOW' THEN 0 WHEN 'MEDIUM' THEN 1 WHEN 'HIGH' THEN 2 ELSE 3 END)
        """;

    List<Subscription> findByUserIdOrderByIdAsc(long userId);

    long countByUserId(long userId);

    boolean existsBySourceId(Long sourceId);

    boolean existsBySourceIdAndUserId(Long sourceId, long userId);

    /** Gives the smallest user ID among the subscribers of the source, or null if there is none. */
    @Query("SELECT MIN(s.userId) FROM Subscription s WHERE s.sourceId = :sourceId")
    Long findMinUserIdBySourceId(@Param("sourceId") Long sourceId);

    /** Gives the subscriptions that can match the alert. The caller must apply {@code MatchRules}. */
    default List<Subscription> findCandidates(Alert alert) {
        int severityRank = alert.getSeverity() == null ? -1 : alert.getSeverity().ordinal();
        if (alert.getLatitude() == null || alert.getLongitude() == null) {
            return findCandidatesWithoutPoint(alert.getAlertType(), alert.getSourceId(),
                alert.getPublishedAt(), severityRank);
        }
        return findCandidatesWithPoint(alert.getAlertType(), alert.getSourceId(), alert.getPublishedAt(),
            severityRank, alert.getLatitude(), alert.getLongitude());
    }

    /** For an alert without a point. A radius subscription cannot match it. */
    @Query(nativeQuery = true, value = CANDIDATE_FILTER + """
           AND location_mode <> 'RADIUS'
         ORDER BY id
        """)
    List<Subscription> findCandidatesWithoutPoint(@Param("alertType") String alertType,
                                                  @Param("sourceId") long sourceId,
                                                  @Param("publishedAt") Instant publishedAt,
                                                  @Param("severityRank") int severityRank);

    /** For an alert with a point. */
    @Query(nativeQuery = true, value = CANDIDATE_FILTER + """
           AND (location_mode <> 'RADIUS'
                OR ST_DWithin(center, CAST(ST_SetSRID(ST_MakePoint(:lon, :lat), 4326) AS geography),
                              radius_km * 1010))
         ORDER BY id
        """)
    List<Subscription> findCandidatesWithPoint(@Param("alertType") String alertType,
                                               @Param("sourceId") long sourceId,
                                               @Param("publishedAt") Instant publishedAt,
                                               @Param("severityRank") int severityRank,
                                               @Param("lat") double latitude,
                                               @Param("lon") double longitude);
}
