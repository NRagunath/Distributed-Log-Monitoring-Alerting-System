package com.logmonitor.anomaly.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.logmonitor.anomaly.entity.LogFeatureEntity;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Repository for fetching feature vectors used in ML model training.
 * Reads from the same log_entries table written by log-preprocessor.
 */
@Repository
public interface LogFeatureRepository extends JpaRepository<LogFeatureEntity, String> {

    @Query(value = "SELECT feature_vector FROM log_entries " +
            "WHERE log_timestamp >= :since AND feature_vector IS NOT NULL " +
            "ORDER BY log_timestamp DESC LIMIT 50000", nativeQuery = true)
    List<String> findFeatureVectorsSince(@Param("since") LocalDateTime since);
}
