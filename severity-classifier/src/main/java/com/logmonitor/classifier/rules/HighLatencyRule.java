package com.logmonitor.classifier.rules;

import com.logmonitor.common.dto.AlertEvent;
import com.logmonitor.common.dto.LogEntry;
import com.logmonitor.common.enums.AlertSeverity;
import com.logmonitor.common.enums.AlertType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Rule: response latency exceeding the threshold generates a HIGH alert.
 * Default threshold: 2000ms (configurable via application.yml).
 */
@Component
public class HighLatencyRule implements ClassificationRule {

    @Value("${classifier.rules.latency.threshold-ms:2000}")
    private long latencyThresholdMs;

    @Override
    public boolean matches(LogEntry entry) {
        return entry.getLatencyMs() > latencyThresholdMs;
    }

    @Override
    public AlertEvent buildAlert(LogEntry entry) {
        return AlertEvent.builder()
                .alertType(AlertType.RULE_BASED)
                .severity(AlertSeverity.HIGH)
                .serviceId(entry.getServiceId())
                .message(String.format("High latency detected in service [%s]: %dms (threshold: %dms)",
                        entry.getServiceId(), entry.getLatencyMs(), latencyThresholdMs))
                .triggerSource("HighLatencyRule")
                .thresholdViolated("latencyMs>" + latencyThresholdMs)
                .sourceLogId(entry.getId())
                .build();
    }

    @Override
    public int priority() {
        return 3;
    }
}
