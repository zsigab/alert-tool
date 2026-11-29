package com.zsigab.alerttool.repository;

import com.zsigab.alerttool.model.Delivery;
import com.zsigab.alerttool.model.DeliveryStatus;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** Reads and saves deliveries. */
public interface DeliveryRepository extends JpaRepository<Delivery, Long> {

    /** Makes a {@code PENDING} delivery. It does nothing and gives 0 if the unique key exists. */
    @Modifying
    @Transactional
    @Query(nativeQuery = true, value = """
        INSERT INTO delivery (subscription_id, alert_id, channel_id, status, attempts, next_attempt_at)
        VALUES (:subscriptionId, :alertId, :channelId, 'PENDING', 0, :nextAttemptAt)
        ON CONFLICT (subscription_id, alert_id, channel_id) DO NOTHING
        """)
    int insertIfAbsent(@Param("subscriptionId") long subscriptionId, @Param("alertId") long alertId,
                       @Param("channelId") long channelId, @Param("nextAttemptAt") Instant nextAttemptAt);

    /** The deliveries with the status whose next try time is not after {@code now}, oldest first. */
    List<Delivery> findByStatusAndNextAttemptAtLessThanEqualOrderByNextAttemptAtAscIdAsc(
        DeliveryStatus status, Instant now, Pageable page);

    long countByStatus(DeliveryStatus status);

    /** The deliveries with the status, newest first. The admin dashboard uses it for failed deliveries. */
    List<Delivery> findByStatusOrderByIdDesc(DeliveryStatus status, Pageable page);

    /** Deletes the deliveries of the alerts that the app fetched before the time. Gives the number of deleted rows. */
    @Modifying
    @Transactional
    @Query(nativeQuery = true, value = """
        DELETE FROM delivery
        WHERE alert_id IN (SELECT id FROM alert WHERE fetched_at < :cutoff)
        """)
    int deleteByAlertFetchedBefore(@Param("cutoff") Instant cutoff);
}
