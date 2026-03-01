package com.logmonitor.common.config;

/**
 * Centralized Kafka topic name constants shared across all microservices.
 * Ensures consistent topic naming without hardcoded strings.
 */
public final class KafkaTopics {

    private KafkaTopics() {
        // Utility class — not instantiable
    }

    /** Raw unstructured log messages from ingestion gateway */
    public static final String RAW_LOGS = "raw-logs";

    /** Structured, parsed, feature-extracted log entries */
    public static final String PARSED_LOGS = "parsed-logs";

    /** Alert events from both rule-based and ML anomaly detectors */
    public static final String ALERTS = "alerts";

    // Partition counts for topic creation reference
    public static final int RAW_LOGS_PARTITIONS = 6;
    public static final int PARSED_LOGS_PARTITIONS = 6;
    public static final int ALERTS_PARTITIONS = 3;
}
