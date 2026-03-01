package com.logmonitor.classifier.rules;

import com.logmonitor.common.dto.AlertEvent;
import com.logmonitor.common.dto.LogEntry;
import com.logmonitor.common.enums.AlertSeverity;
import com.logmonitor.common.enums.AlertType;
import com.logmonitor.common.enums.LogLevel;
import org.springframework.stereotype.Component;

/**
 * Rule: any FATAL log level immediately generates a CRITICAL alert.
 */
@Component
public class FatalLogRule implements ClassificationRule {

    @Override
    public boolean matches(LogEntry entry) {
        return entry.getLogLevel() == LogLevel.FATAL;
    }

    @Override
    public AlertEvent buildAlert(LogEntry entry) {
        return AlertEvent.builder()
                .alertType(AlertType.RULE_BASED)
                .severity(AlertSeverity.CRITICAL)
                .serviceId(entry.getServiceId())
                .message(String.format("FATAL log detected in service [%s]: %s",
                        entry.getServiceId(), entry.getParsedMessage()))
                .triggerSource("FatalLogRule")
                .thresholdViolated("logLevel=FATAL")
                .sourceLogId(entry.getId())
                .build();
    }

    @Override
    public int priority() {
        return 1;
    }
}
