package com.logmonitor.classifier.rules;

import com.logmonitor.common.dto.AlertEvent;
import com.logmonitor.common.dto.LogEntry;
import com.logmonitor.common.enums.AlertSeverity;
import com.logmonitor.common.enums.AlertType;
import com.logmonitor.common.enums.LogLevel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Rule: more than N ERROR logs from the same service within a sliding time
 * window
 * constitutes an error burst → CRITICAL alert.
 *
 * Uses Redis INCR with a TTL-based sliding window per service.
 */
@Slf4j
@Component
public class ErrorBurstRule implements ClassificationRule {

    @Value("${classifier.rules.error-burst.threshold:10}")
    private int burstThreshold;

    @Value("${classifier.rules.error-burst.window-seconds:60}")
    private int windowSeconds;

    private final StringRedisTemplate redisTemplate;

    public ErrorBurstRule(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Override
    public boolean matches(LogEntry entry) {
        if (entry.getLogLevel() != LogLevel.ERROR) {
            return false;
        }
        try {
            String key = "errorburst:" + entry.getServiceId();
            Long count = redisTemplate.opsForValue().increment(key);
            if (count != null && count == 1) {
                // First occurrence — set the window TTL
                redisTemplate.expire(key, Duration.ofSeconds(windowSeconds));
            }
            return count != null && count > burstThreshold;
        } catch (Exception e) {
            log.warn("Redis unavailable for ErrorBurstRule, skipping burst check: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public AlertEvent buildAlert(LogEntry entry) {
        return AlertEvent.builder()
                .alertType(AlertType.RULE_BASED)
                .severity(AlertSeverity.CRITICAL)
                .serviceId(entry.getServiceId())
                .message(String.format("Error burst detected in service [%s]: more than %d errors in %d seconds",
                        entry.getServiceId(), burstThreshold, windowSeconds))
                .triggerSource("ErrorBurstRule")
                .thresholdViolated("errorCount>" + burstThreshold + " within " + windowSeconds + "s")
                .sourceLogId(entry.getId())
                .build();
    }

    @Override
    public int priority() {
        return 4;
    }
}
