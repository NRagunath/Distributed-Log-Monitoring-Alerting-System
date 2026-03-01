package com.logmonitor.preprocessor.repository;

import com.logmonitor.common.enums.LogLevel;
import com.logmonitor.preprocessor.entity.LogEntryEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * JPA repository for log entry persistence and retrieval queries.
 */
@Repository
public interface LogEntryRepository extends JpaRepository<LogEntryEntity, String> {

    Page<LogEntryEntity> findByServiceId(String serviceId, Pageable pageable);

    Page<LogEntryEntity> findByServiceIdAndLogLevel(String serviceId, LogLevel logLevel, Pageable pageable);

    Page<LogEntryEntity> findByServiceIdAndTimestampBetween(
            String serviceId, LocalDateTime from, LocalDateTime to, Pageable pageable);

    Page<LogEntryEntity> findByLogLevel(LogLevel logLevel, Pageable pageable);

    @Query("SELECT l FROM LogEntryEntity l WHERE l.serviceId = :serviceId " +
            "AND l.logLevel = :level AND l.timestamp BETWEEN :from AND :to")
    Page<LogEntryEntity> findByServiceIdAndLevelBetween(
            @Param("serviceId") String serviceId,
            @Param("level") LogLevel level,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to,
            Pageable pageable);

    @Query("SELECT COUNT(l) FROM LogEntryEntity l WHERE l.serviceId = :serviceId " +
            "AND l.logLevel = :level AND l.timestamp >= :since")
    long countByServiceIdAndLogLevelSince(
            @Param("serviceId") String serviceId,
            @Param("level") LogLevel level,
            @Param("since") LocalDateTime since);

    @Query("SELECT l FROM LogEntryEntity l WHERE l.serviceId = :serviceId " +
            "ORDER BY l.timestamp DESC")
    List<LogEntryEntity> findLatestByServiceId(@Param("serviceId") String serviceId, Pageable pageable);

    // Used by anomaly detector for training data retrieval
    @Query("SELECT l FROM LogEntryEntity l WHERE l.timestamp >= :since AND l.featureVector IS NOT NULL")
    List<LogEntryEntity> findRecentWithFeatureVectors(@Param("since") LocalDateTime since);
}
