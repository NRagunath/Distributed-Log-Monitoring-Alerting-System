package com.logmonitor.alert.entity;

import com.logmonitor.common.enums.AlertSeverity;
import com.logmonitor.common.enums.AlertType;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * JPA entity persisting all dispatched alerts for auditing and history queries.
 */
@Entity
@Table(name = "alerts", indexes = {
        @Index(name = "idx_alert_service", columnList = "service_id"),
        @Index(name = "idx_alert_severity", columnList = "severity"),
        @Index(name = "idx_alert_triggered", columnList = "triggered_at"),
        @Index(name = "idx_alert_type", columnList = "alert_type")
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AlertEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false, updatable = false)
    private String id;

    @Enumerated(EnumType.STRING)
    @Column(name = "alert_type", length = 20)
    private AlertType alertType;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", length = 20)
    private AlertSeverity severity;

    @Column(name = "service_id", length = 100)
    private String serviceId;

    @Column(name = "message", columnDefinition = "TEXT")
    private String message;

    @Column(name = "trigger_source", length = 100)
    private String triggerSource;

    @Column(name = "anomaly_score")
    private Double anomalyScore;

    @Column(name = "threshold_violated", length = 200)
    private String thresholdViolated;

    @Column(name = "source_log_id", length = 36)
    private String sourceLogId;

    @Column(name = "notified")
    @Builder.Default
    private boolean notified = false;

    @Column(name = "acknowledged")
    @Builder.Default
    private boolean acknowledged = false;

    @Column(name = "triggered_at")
    private LocalDateTime triggeredAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
