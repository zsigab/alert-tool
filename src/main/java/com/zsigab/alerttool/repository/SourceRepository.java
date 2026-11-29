package com.zsigab.alerttool.repository;

import com.zsigab.alerttool.model.Source;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** Reads sources and saves their poll status. */
public interface SourceRepository extends JpaRepository<Source, Long> {

    List<Source> findByEnabledTrueOrderByIdAsc();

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
