package com.logmonitor.classifier.rules;

import com.logmonitor.common.dto.AlertEvent;
import com.logmonitor.common.dto.LogEntry;
import com.logmonitor.common.enums.AlertSeverity;
import com.logmonitor.common.enums.AlertType;
import com.logmonitor.common.enums.LogLevel;
import org.springframework.stereotype.Component;

/**
 * Rule: ERROR level logs generate a HIGH severity alert.
 */
@Component
public class ErrorLevelRule implements ClassificationRule {

    @Override
    public boolean matches(LogEntry entry) {
        return entry.getLogLevel() == LogLevel.ERROR;
    }

    @Override
    public AlertEvent buildAlert(LogEntry entry) {
        return AlertEvent.builder()
                .alertType(AlertType.RULE_BASED)
                .severity(AlertSeverity.HIGH)
                .serviceId(entry.getServiceId())
                .message(String.format("ERROR log in service [%s]: %s",
                        entry.getServiceId(), entry.getParsedMessage()))
                .triggerSource("ErrorLevelRule")
                .thresholdViolated("logLevel=ERROR")
                .sourceLogId(entry.getId())
                .build();
    }

    @Override
    public int priority() {
        return 2;
    }
}
