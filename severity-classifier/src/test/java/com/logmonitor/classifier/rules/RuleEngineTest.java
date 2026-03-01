package com.logmonitor.classifier.rules;

import com.logmonitor.common.dto.AlertEvent;
import com.logmonitor.common.dto.LogEntry;
import com.logmonitor.common.enums.AlertSeverity;
import com.logmonitor.common.enums.AlertType;
import com.logmonitor.common.enums.LogLevel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the RuleEngine and individual classification rules.
 */
@ExtendWith(MockitoExtension.class)
class RuleEngineTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    private RuleEngine ruleEngine;
    private FatalLogRule fatalLogRule;
    private ErrorLevelRule errorLevelRule;
    private HighLatencyRule highLatencyRule;
    private ErrorBurstRule errorBurstRule;

    @BeforeEach
    void setUp() {
        fatalLogRule = new FatalLogRule();
        errorLevelRule = new ErrorLevelRule();
        highLatencyRule = new HighLatencyRule();
        errorBurstRule = new ErrorBurstRule(redisTemplate);
        ruleEngine = new RuleEngine(List.of(fatalLogRule, errorLevelRule, highLatencyRule, errorBurstRule));
    }

    private LogEntry entryWith(LogLevel level, long latencyMs) {
        return LogEntry.builder()
                .id("test-id")
                .serviceId("svc-test")
                .rawMessage("test log")
                .parsedMessage("test log")
                .logLevel(level)
                .latencyMs(latencyMs)
                .timestamp(LocalDateTime.now())
                .build();
    }

    // ========== FatalLogRule ==========

    @Test
    @DisplayName("FATAL log → CRITICAL alert generated")
    void testFatalRule_FatalLog_GeneratesCriticalAlert() {
        LogEntry entry = entryWith(LogLevel.FATAL, -1);
        List<AlertEvent> alerts = ruleEngine.evaluate(entry);

        assertThat(alerts).isNotEmpty();
        AlertEvent alert = alerts.stream()
                .filter(a -> "FatalLogRule".equals(a.getTriggerSource()))
                .findFirst().orElseThrow();
        assertThat(alert.getSeverity()).isEqualTo(AlertSeverity.CRITICAL);
        assertThat(alert.getAlertType()).isEqualTo(AlertType.RULE_BASED);
        assertThat(alert.getServiceId()).isEqualTo("svc-test");
    }

    @Test
    @DisplayName("INFO log → no FATAL rule alert")
    void testFatalRule_InfoLog_NoAlert() {
        LogEntry entry = entryWith(LogLevel.INFO, -1);
        assertThat(fatalLogRule.matches(entry)).isFalse();
    }

    // ========== ErrorLevelRule ==========

    @Test
    @DisplayName("ERROR log → HIGH severity alert")
    void testErrorRule_ErrorLog_GeneratesHighAlert() {
        LogEntry entry = entryWith(LogLevel.ERROR, -1);
        List<AlertEvent> alerts = ruleEngine.evaluate(entry);

        AlertEvent alert = alerts.stream()
                .filter(a -> "ErrorLevelRule".equals(a.getTriggerSource()))
                .findFirst().orElseThrow();
        assertThat(alert.getSeverity()).isEqualTo(AlertSeverity.HIGH);
    }

    @Test
    @DisplayName("WARN log → no error rule alert")
    void testErrorRule_WarnLog_NoAlert() {
        LogEntry entry = entryWith(LogLevel.WARN, -1);
        assertThat(errorLevelRule.matches(entry)).isFalse();
    }

    // ========== HighLatencyRule ==========

    @Test
    @DisplayName("Latency 3000ms (>2000ms threshold) → HIGH alert")
    void testLatencyRule_HighLatency_GeneratesAlert() {
        LogEntry entry = entryWith(LogLevel.INFO, 3000);
        List<AlertEvent> alerts = ruleEngine.evaluate(entry);

        AlertEvent alert = alerts.stream()
                .filter(a -> "HighLatencyRule".equals(a.getTriggerSource()))
                .findFirst().orElseThrow();
        assertThat(alert.getSeverity()).isEqualTo(AlertSeverity.HIGH);
        assertThat(alert.getThresholdViolated()).contains("latencyMs");
    }

    @Test
    @DisplayName("Latency 100ms (below threshold) → no latency alert")
    void testLatencyRule_LowLatency_NoAlert() {
        LogEntry entry = entryWith(LogLevel.INFO, 100);
        assertThat(highLatencyRule.matches(entry)).isFalse();
    }

    @Test
    @DisplayName("No latency (-1) → no latency rule alert")
    void testLatencyRule_NoLatency_NoAlert() {
        LogEntry entry = entryWith(LogLevel.INFO, -1);
        assertThat(highLatencyRule.matches(entry)).isFalse();
    }

    // ========== ErrorBurstRule ==========

    @Test
    @DisplayName("11th ERROR → burst CRITICAL alert (Redis count > threshold)")
    void testBurstRule_ExceedsThreshold_GeneratesCriticalAlert() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.increment(anyString())).thenReturn(11L);

        LogEntry entry = entryWith(LogLevel.ERROR, -1);
        assertThat(errorBurstRule.matches(entry)).isTrue();

        AlertEvent alert = errorBurstRule.buildAlert(entry);
        assertThat(alert.getSeverity()).isEqualTo(AlertSeverity.CRITICAL);
        assertThat(alert.getTriggerSource()).isEqualTo("ErrorBurstRule");
    }

    @Test
    @DisplayName("5th ERROR (below threshold) → no burst alert")
    void testBurstRule_BelowThreshold_NoAlert() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.increment(anyString())).thenReturn(5L);

        LogEntry entry = entryWith(LogLevel.ERROR, -1);
        assertThat(errorBurstRule.matches(entry)).isFalse();
    }

    @Test
    @DisplayName("ERROR burst rule skipped if log level is WARN")
    void testBurstRule_WarnLevel_NotTriggered() {
        LogEntry entry = entryWith(LogLevel.WARN, -1);
        assertThat(errorBurstRule.matches(entry)).isFalse();
    }

    // ========== Multi-rule scenarios ==========

    @Test
    @DisplayName("FATAL log with high latency → both FatalLogRule and HighLatencyRule fire")
    void testMultiRule_FatalWithHighLatency_TwoAlerts() {
        LogEntry entry = entryWith(LogLevel.FATAL, 5000);
        List<AlertEvent> alerts = ruleEngine.evaluate(entry);

        assertThat(alerts).hasSizeGreaterThanOrEqualTo(2);
        assertThat(alerts.stream().anyMatch(a -> "FatalLogRule".equals(a.getTriggerSource()))).isTrue();
        assertThat(alerts.stream().anyMatch(a -> "HighLatencyRule".equals(a.getTriggerSource()))).isTrue();
    }
}
