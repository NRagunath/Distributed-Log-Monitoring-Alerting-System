package com.logmonitor.anomaly.entity;

import jakarta.persistence.*;
import lombok.Data;

/**
 * Lightweight read-only entity mapping to the log_entries table
 * created by log-preprocessor. Used only for reading feature_vector data
 * for ML model training. No writes happen from this service.
 */
@Entity
@Table(name = "log_entries")
@Data
public class LogFeatureEntity {

    @Id
    @Column(name = "id")
    private String id;

    @Column(name = "service_id")
    private String serviceId;

    @Column(name = "feature_vector", columnDefinition = "TEXT")
    private String featureVector;

    @Column(name = "log_timestamp")
    private java.time.LocalDateTime timestamp;
}
