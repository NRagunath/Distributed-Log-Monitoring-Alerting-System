package com.logmonitor.common.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.datatype.jsr310.deser.LocalDateTimeDeserializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateTimeSerializer;
import com.logmonitor.common.enums.AlertSeverity;
import com.logmonitor.common.enums.AlertType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Alert event DTO published to the Kafka 'alerts' topic.
 * Consumed by the Alert Manager service for notification dispatch.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AlertEvent implements Serializable {

    private static final long serialVersionUID = 1L;

    /** Unique alert identifier */
    @Builder.Default
    private String alertId = UUID.randomUUID().toString();

    /** Source of the alert (rule-based or ML anomaly) */
    private AlertType alertType;

    /** Alert severity for routing and prioritization */
    private AlertSeverity severity;

    /** Service which triggered the alert */
    private String serviceId;

    /** Human-readable alert message */
    private String message;

    /** Rule or model that triggered the alert */
    private String triggerSource;

    /** Anomaly score (0-1) — populated for ANOMALY type alerts */
    private Double anomalyScore;

    /** Threshold value that was violated — populated for RULE_BASED alerts */
    private String thresholdViolated;

    /** Log entry ID that triggered this alert */
    private String sourceLogId;

    /** When the alert was generated */
    @JsonSerialize(using = LocalDateTimeSerializer.class)
    @JsonDeserialize(using = LocalDateTimeDeserializer.class)
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    @Builder.Default
    private LocalDateTime triggeredAt = LocalDateTime.now();

    /**
     * Returns a fingerprint string for deduplication (serviceId + type +
     * triggerSource).
     */
    public String getDeduplicationKey() {
        return String.format("%s:%s:%s", serviceId, alertType, triggerSource);
    }
}
