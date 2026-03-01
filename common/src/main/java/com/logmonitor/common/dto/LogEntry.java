package com.logmonitor.common.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.datatype.jsr310.deser.LocalDateTimeDeserializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateTimeSerializer;
import com.logmonitor.common.enums.LogLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * Structured log entry DTO shared across all microservices via Kafka.
 * Represents a fully parsed and feature-extracted log event.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LogEntry implements Serializable {

    private static final long serialVersionUID = 1L;

    /** Unique identifier (UUID) assigned by ingestion gateway */
    private String id;

    /** Source microservice identifier */
    private String serviceId;

    /** Original unparsed log message */
    private String rawMessage;

    /** Cleaned parsed log message (stack traces separated) */
    private String parsedMessage;

    /** Classified log severity level */
    private LogLevel logLevel;

    /** Extracted execution latency in milliseconds (-1 if not present) */
    private long latencyMs;

    /** Thread name extracted from log message */
    private String threadName;

    /** Class/logger name extracted from log */
    private String className;

    /** Extracted error code or exception class name */
    private String errorCode;

    /** Stack trace if present */
    private String stackTrace;

    /** Normalized feature vector for ML processing */
    private double[] featureVector;

    /** Additional key-value attributes extracted during parsing */
    @Builder.Default
    private Map<String, String> attributes = new HashMap<>();

    /** Log event timestamp (from source log message) */
    @JsonSerialize(using = LocalDateTimeSerializer.class)
    @JsonDeserialize(using = LocalDateTimeDeserializer.class)
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime timestamp;

    /** When this log was received by the ingestion gateway */
    @JsonSerialize(using = LocalDateTimeSerializer.class)
    @JsonDeserialize(using = LocalDateTimeDeserializer.class)
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime receivedAt;
}
