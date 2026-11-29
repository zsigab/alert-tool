package com.zsigab.alerttool.repository;

import com.zsigab.alerttool.model.Alert;
import org.springframework.data.jpa.repository.JpaRepository;

/** Reads and saves alerts. An alert is unique by source and external ID. */
public interface AlertRepository extends JpaRepository<Alert, Long> {

    boolean existsBySourceIdAndExternalId(long sourceId, String externalId);
}
