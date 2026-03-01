package com.logmonitor.common.enums;

/**
 * Alert type categorizing the source of the alert trigger.
 */
public enum AlertType {
    RULE_BASED,    // Triggered by rule engine threshold violations
    ANOMALY,       // Triggered by ML Isolation Forest anomaly detection
    SYSTEM         // System-level alerts (e.g., service down)
}
