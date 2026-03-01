package com.logmonitor.preprocessor.parser;

import com.logmonitor.common.dto.LogEntry;
import com.logmonitor.common.enums.LogLevel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link LogParsingEngine} and {@link FeatureExtractor}.
 */
class LogParsingEngineTest {

    private LogParsingEngine engine;
    private FeatureExtractor featureExtractor;

    @BeforeEach
    void setUp() {
        engine = new LogParsingEngine();
        featureExtractor = new FeatureExtractor();
    }

    private LogEntry baseEntry(String message) {
        return LogEntry.builder()
                .id("test-id")
                .serviceId("svc-test")
                .rawMessage(message)
                .receivedAt(LocalDateTime.now())
                .timestamp(LocalDateTime.now())
                .build();
    }

    // ========== LogParsingEngine Tests ==========

    @Test
    @DisplayName("Parses valid Log4j format → correct level, class, message")
    void testParseLog4j_ValidFormat_CorrectFields() {
        String raw = "2024-01-01 10:00:00 ERROR [main] com.example.UserService - NullPointerException at line 42";
        LogEntry result = engine.parse(baseEntry(raw));

        assertThat(result.getLogLevel()).isEqualTo(LogLevel.ERROR);
        assertThat(result.getClassName()).isEqualTo("com.example.UserService");
        assertThat(result.getThreadName()).isEqualTo("main");
        assertThat(result.getParsedMessage()).contains("NullPointerException at line 42");
    }

    @Test
    @DisplayName("Parses WARN level Log4j entry correctly")
    void testParseLog4j_WarnLevel_CorrectLevel() {
        String raw = "2024-01-01 10:00:00 WARN [http-nio-8080] com.example.Service - Slow response [duration=2500ms]";
        LogEntry result = engine.parse(baseEntry(raw));

        assertThat(result.getLogLevel()).isEqualTo(LogLevel.WARN);
        assertThat(result.getLatencyMs()).isEqualTo(2500L);
    }

    @Test
    @DisplayName("Parses JSON structured log → correct level and message")
    void testParseJsonLog_ValidJson_CorrectFields() {
        String raw = "{\"level\":\"ERROR\",\"message\":\"Database connection failed\",\"thread\":\"pool-1\",\"logger\":\"com.db.Pool\"}";
        LogEntry result = engine.parse(baseEntry(raw));

        assertThat(result.getLogLevel()).isEqualTo(LogLevel.ERROR);
        assertThat(result.getParsedMessage()).isEqualTo("Database connection failed");
    }

    @Test
    @DisplayName("Parses bracket-level format → correct level")
    void testParseBracketLevel_ValidFormat_CorrectLevel() {
        String raw = "[FATAL] 2024-01-01 10:00:00 System out of memory — halting";
        LogEntry result = engine.parse(baseEntry(raw));

        assertThat(result.getLogLevel()).isEqualTo(LogLevel.FATAL);
    }

    @Test
    @DisplayName("Malformed log with no level → defaults to INFO")
    void testParseFallback_MalformedLog_DefaultsToInfo() {
        String raw = "this is some random log text with no known format";
        LogEntry result = engine.parse(baseEntry(raw));

        assertThat(result.getLogLevel()).isEqualTo(LogLevel.INFO);
        assertThat(result.getParsedMessage()).isNotNull();
    }

    @Test
    @DisplayName("Extracts latency from [duration=250ms] token")
    void testExtractLatency_DurationToken_CorrectMs() {
        String raw = "2024-01-01 10:00:00 INFO [main] com.example.Api - Request completed [duration=250ms]";
        LogEntry result = engine.parse(baseEntry(raw));

        assertThat(result.getLatencyMs()).isEqualTo(250L);
    }

    @Test
    @DisplayName("Extracts exception class as error code")
    void testExtractErrorCode_ExceptionInMessage_CorrectCode() {
        String raw = "2024-01-01 10:00:00 ERROR [main] com.example.Service - Caused by: NullPointerException: value was null";
        LogEntry result = engine.parse(baseEntry(raw));

        assertThat(result.getErrorCode()).isEqualTo("NullPointerException");
    }

    @Test
    @DisplayName("Null raw message → returns entry unchanged")
    void testParse_NullMessage_ReturnsUnchanged() {
        LogEntry entry = baseEntry(null);
        LogEntry result = engine.parse(entry);

        assertThat(result).isNotNull();
    }

    // ========== FeatureExtractor Tests ==========

    @Test
    @DisplayName("Feature vector has correct length")
    void testExtractFeatures_CorrectVectorLength() {
        LogEntry entry = engine.parse(baseEntry(
                "2024-01-01 10:00:00 INFO [main] com.example.App - Service started"));
        double[] features = featureExtractor.extractFeatures(entry);

        assertThat(features).hasSize(FeatureExtractor.FEATURE_VECTOR_LENGTH);
    }

    @Test
    @DisplayName("ERROR log → feature[0] = 4.0")
    void testExtractFeatures_ErrorLog_CorrectLevelFeature() {
        LogEntry entry = LogEntry.builder()
                .id("x").serviceId("s")
                .rawMessage("error").logLevel(LogLevel.ERROR)
                .timestamp(LocalDateTime.of(2024, 1, 1, 10, 0))
                .build();
        double[] features = featureExtractor.extractFeatures(entry);

        assertThat(features[0]).isEqualTo(4.0);
    }

    @Test
    @DisplayName("FATAL log → feature[0] = 5.0")
    void testExtractFeatures_FatalLog_CorrectLevelFeature() {
        LogEntry entry = LogEntry.builder()
                .id("x").serviceId("s")
                .rawMessage("fatal").logLevel(LogLevel.FATAL)
                .timestamp(LocalDateTime.now())
                .build();
        double[] features = featureExtractor.extractFeatures(entry);

        assertThat(features[0]).isEqualTo(5.0);
    }

    @Test
    @DisplayName("Latency 5000ms → feature[1] = 1.0 (capped)")
    void testExtractFeatures_MaxLatency_FeatureCappedAt1() {
        LogEntry entry = LogEntry.builder()
                .id("x").serviceId("s").rawMessage("slow")
                .logLevel(LogLevel.WARN).latencyMs(5000)
                .timestamp(LocalDateTime.now()).build();
        double[] features = featureExtractor.extractFeatures(entry);

        assertThat(features[1]).isEqualTo(1.0);
    }

    @Test
    @DisplayName("Log with stack trace → feature[4] = 1.0")
    void testExtractFeatures_WithStackTrace_FeatureIsOne() {
        LogEntry entry = LogEntry.builder()
                .id("x").serviceId("s").rawMessage("err")
                .logLevel(LogLevel.ERROR)
                .stackTrace("at com.example.Foo.bar(Foo.java:42)")
                .timestamp(LocalDateTime.now()).build();
        double[] features = featureExtractor.extractFeatures(entry);

        assertThat(features[4]).isEqualTo(1.0);
    }

    @Test
    @DisplayName("All features are in range [0, 1] except logLevel ordinal")
    void testExtractFeatures_AllFeaturesNormalized() {
        LogEntry entry = engine.parse(baseEntry(
                "2024-01-01 14:30:00 WARN [pool-1] com.svc.Handler - Slow query [latency=1000ms]"));
        double[] features = featureExtractor.extractFeatures(entry);

        // features[0] can be 0-5, rest should be 0-1
        for (int i = 1; i < features.length; i++) {
            assertThat(features[i]).isBetween(0.0, 1.0);
        }
    }
}
