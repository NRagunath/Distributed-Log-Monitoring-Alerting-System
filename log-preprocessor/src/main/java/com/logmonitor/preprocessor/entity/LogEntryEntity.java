package com.logmonitor.preprocessor.entity;

import com.logmonitor.common.enums.LogLevel;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * JPA entity for persisting structured log entries to MySQL.
 * Indexed on serviceId, logLevel, and timestamp for search performance.
 */
@Entity
@Table(name = "log_entries", indexes = {
        @Index(name = "idx_service_id", columnList = "service_id"),
        @Index(name = "idx_log_level", columnList = "log_level"),
        @Index(name = "idx_timestamp", columnList = "log_timestamp"),
        @Index(name = "idx_service_level_time", columnList = "service_id, log_level, log_timestamp")
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LogEntryEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false, updatable = false)
    private String id;

    @Column(name = "service_id", length = 100, nullable = false)
    private String serviceId;

    @Column(name = "raw_message", columnDefinition = "TEXT")
    private String rawMessage;

    @Column(name = "parsed_message", columnDefinition = "TEXT")
    private String parsedMessage;

    @Enumerated(EnumType.STRING)
    @Column(name = "log_level", length = 10)
    private LogLevel logLevel;

    @Column(name = "latency_ms")
    private long latencyMs;

    @Column(name = "thread_name", length = 200)
    private String threadName;

    @Column(name = "class_name", length = 300)
    private String className;

    @Column(name = "error_code", length = 200)
    private String errorCode;

    @Column(name = "stack_trace", columnDefinition = "TEXT")
    private String stackTrace;

    @Column(name = "feature_vector", columnDefinition = "TEXT")
    private String featureVector; // JSON array of doubles

    @Column(name = "log_timestamp")
    private LocalDateTime timestamp;

    @Column(name = "received_at")
    private LocalDateTime receivedAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
