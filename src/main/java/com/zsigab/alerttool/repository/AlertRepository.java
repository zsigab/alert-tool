package com.zsigab.alerttool.repository;

import com.zsigab.alerttool.model.Alert;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** Reads and saves alerts. An alert is unique by source and external ID. */
public interface AlertRepository extends JpaRepository<Alert, Long> {

    boolean existsBySourceIdAndExternalId(long sourceId, String externalId);

    /** Deletes the alerts that the app fetched before the time. Gives the number of deleted rows. */
    @Modifying
    @Transactional
    @Query(nativeQuery = true, value = "DELETE FROM alert WHERE fetched_at < :cutoff")
    int deleteByFetchedAtBefore(@Param("cutoff") Instant cutoff);
}
