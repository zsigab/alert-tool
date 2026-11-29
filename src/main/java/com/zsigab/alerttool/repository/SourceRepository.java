package com.zsigab.alerttool.repository;

import com.zsigab.alerttool.model.Source;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** Reads sources and saves their poll status. */
public interface SourceRepository extends JpaRepository<Source, Long> {

    List<Source> findByEnabledTrueOrderByIdAsc();

    /**
     * Gives the sources to poll: enabled shipped sources, and enabled sources of users that have at
     * least one enabled subscription. A source of a user without a subscription is not polled.
     */
    @Query("""
        SELECT s FROM Source s
         WHERE s.enabled = true
           AND (s.ownerId IS NULL
                OR EXISTS (SELECT 1 FROM Subscription sub WHERE sub.sourceId = s.id AND sub.enabled = true))
         ORDER BY s.id
        """)
    List<Source> findPollable();

    long countByOwnerId(Long ownerId);

    List<Source> findAllByOrderByIdAsc();

    Optional<Source> findByUrl(String url);

    /**
     * Finds the source by URL and locks the row until the end of the transaction ({@code FOR UPDATE}).
     * Use it where a delete and a create of the same custom feed can run at the same time.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Source s WHERE s.url = :url")
    Optional<Source> findByUrlForUpdate(@Param("url") String url);

    /** Finds the source by ID and locks the row until the end of the transaction. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Source s WHERE s.id = :id")
    Optional<Source> findByIdForUpdate(@Param("id") long id);

    /** Gives the custom source to a new owner. It writes only {@code owner_id}. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Source s SET s.ownerId = :ownerId WHERE s.id = :id")
    int setOwner(@Param("id") long id, @Param("ownerId") long ownerId);

    /** Turns a source on or off. It writes only {@code enabled}. Gives the number of changed rows. */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("UPDATE Source s SET s.enabled = :enabled WHERE s.id = :id")
    int setEnabled(@Param("id") long id, @Param("enabled") boolean enabled);

    /**
     * Saves the result of a poll. The ETag and Last-Modified values stay as they are if the new
     * values are null. The update writes only the status columns.
     */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("""
        UPDATE Source s
           SET s.lastPolledAt = :polledAt, s.lastStatus = :status,
               s.etag = COALESCE(:etag, s.etag), s.lastModified = COALESCE(:lastModified, s.lastModified)
         WHERE s.id = :id
        """)
    void saveStatus(@Param("id") long id, @Param("polledAt") Instant polledAt, @Param("status") String status,
                    @Param("etag") String etag, @Param("lastModified") String lastModified);
}
