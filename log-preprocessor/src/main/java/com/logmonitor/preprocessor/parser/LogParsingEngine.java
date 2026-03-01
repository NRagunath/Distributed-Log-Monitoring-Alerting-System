package com.logmonitor.preprocessor.parser;

import com.logmonitor.common.dto.LogEntry;
import com.logmonitor.common.enums.LogLevel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Custom log parsing engine.
 * Supports Log4j/Logback pattern, JSON structured logs, and generic message
 * formats.
 * Tokenizes raw log messages into structured fields on the LogEntry.
 */
@Slf4j
@Component
public class LogParsingEngine {

    // Log4j/Logback pattern: "2024-01-01 10:00:00 ERROR [thread-name]
    // com.example.Class - message"
    private static final Pattern LOG4J_PATTERN = Pattern.compile(
            "^(\\d{4}-\\d{2}-\\d{2}[T ]\\d{2}:\\d{2}:\\d{2}(?:\\.\\d+)?)\\s+" +
                    "(TRACE|DEBUG|INFO|WARN|ERROR|FATAL)\\s+" +
                    "(?:\\[([^\\]]+)\\]\\s+)?" +
                    "([\\w.$]+(?:\\.[\\w$]+)*)\\s+-\\s+(.*)",
            Pattern.DOTALL);

    // Pattern with brackets around level: "[ERROR] 2024-01-01 message"
    private static final Pattern BRACKET_LEVEL_PATTERN = Pattern.compile(
            "^\\[(TRACE|DEBUG|INFO|WARN|ERROR|FATAL)]\\s+" +
                    "(\\d{4}-\\d{2}-\\d{2}[T ]\\d{2}:\\d{2}:\\d{2})?\\s*(.*)",
            Pattern.DOTALL);

    // Latency extraction: [duration=250ms] or duration=250ms or latency=250ms
    private static final Pattern LATENCY_PATTERN = Pattern.compile(
            "(?:duration|latency|elapsed)\\s*=\\s*(\\d+)\\s*ms", Pattern.CASE_INSENSITIVE);

    // Exception/error class extraction
    private static final Pattern EXCEPTION_PATTERN = Pattern.compile(
            "([A-Z][a-zA-Z]+Exception|[A-Z][a-zA-Z]+Error)(?::\\s*(.*))?");

    private static final DateTimeFormatter[] FORMATTERS = {
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS"),
            DateTimeFormatter.ISO_LOCAL_DATE_TIME,
    };

    /**
     * Parses a raw log message and enriches the given LogEntry with structured
     * fields.
     *
     * @param entry the LogEntry populated with id, serviceId, rawMessage,
     *              receivedAt
     * @return the enriched LogEntry with all parsed fields populated
     */
    public LogEntry parse(LogEntry entry) {
        String raw = entry.getRawMessage();
        if (raw == null || raw.isBlank()) {
            return entry;
        }

        String trimmed = raw.trim();
        LogEntry.LogEntryBuilder builder = entry.toBuilder();

        // Try Log4j/Logback pattern first
        Matcher log4jMatcher = LOG4J_PATTERN.matcher(trimmed);
        if (log4jMatcher.matches()) {
            return parseLog4j(builder, log4jMatcher, trimmed);
        }

        // Try bracket-level pattern
        Matcher bracketMatcher = BRACKET_LEVEL_PATTERN.matcher(trimmed);
        if (bracketMatcher.matches()) {
            return parseBracketLevel(builder, bracketMatcher, trimmed);
        }

        // Try JSON structured log
        if (trimmed.startsWith("{")) {
            return parseJsonLog(builder, trimmed, entry.getTimestamp());
        }

        // Fallback: best-effort extraction
        return parseFallback(builder, trimmed);
    }

    private LogEntry parseLog4j(LogEntry.LogEntryBuilder builder, Matcher m, String raw) {
        LocalDateTime ts = parseTimestamp(m.group(1));
        LogLevel level = LogLevel.fromString(m.group(2));
        String thread = m.group(3) != null ? m.group(3) : "unknown";
        String className = m.group(4);
        String message = m.group(5);

        String stackTrace = null;
        String parsedMessage = message;
        int newlineIdx = message.indexOf('\n');
        if (newlineIdx > 0) {
            parsedMessage = message.substring(0, newlineIdx).trim();
            stackTrace = message.substring(newlineIdx).trim();
        }

        Map<String, String> attrs = extractAttributes(raw);
        long latency = extractLatency(raw);
        String errorCode = extractErrorCode(raw);

        return builder
                .logLevel(level)
                .timestamp(ts)
                .threadName(thread)
                .className(className)
                .parsedMessage(parsedMessage)
                .stackTrace(stackTrace)
                .latencyMs(latency)
                .errorCode(errorCode)
                .attributes(attrs)
                .build();
    }

    private LogEntry parseBracketLevel(LogEntry.LogEntryBuilder builder, Matcher m, String raw) {
        LogLevel level = LogLevel.fromString(m.group(1));
        LocalDateTime ts = m.group(2) != null ? parseTimestamp(m.group(2)) : LocalDateTime.now();
        String message = m.group(3);

        return builder
                .logLevel(level)
                .timestamp(ts)
                .parsedMessage(message)
                .latencyMs(extractLatency(raw))
                .errorCode(extractErrorCode(raw))
                .attributes(extractAttributes(raw))
                .build();
    }

    private LogEntry parseJsonLog(LogEntry.LogEntryBuilder builder, String raw, LocalDateTime fallbackTs) {
        // Simple JSON field extraction without full JSON parsing to avoid dependency
        Map<String, String> attrs = new HashMap<>();
        Pattern jsonFieldPattern = Pattern.compile("\"(\\w+)\"\\s*:\\s*\"([^\"]+)\"");
        Matcher m = jsonFieldPattern.matcher(raw);
        while (m.find()) {
            attrs.put(m.group(1), m.group(2));
        }

        LogLevel level = LogLevel.fromString(attrs.getOrDefault("level",
                attrs.getOrDefault("severity", "INFO")));
        String message = attrs.getOrDefault("message", attrs.getOrDefault("msg", raw));
        LocalDateTime ts = attrs.containsKey("timestamp")
                ? parseTimestamp(attrs.get("timestamp"))
                : fallbackTs;

        return builder
                .logLevel(level)
                .timestamp(ts != null ? ts : LocalDateTime.now())
                .parsedMessage(message)
                .threadName(attrs.getOrDefault("thread", "unknown"))
                .className(attrs.getOrDefault("logger", attrs.getOrDefault("class", "unknown")))
                .latencyMs(extractLatency(raw))
                .errorCode(extractErrorCode(raw))
                .attributes(attrs)
                .build();
    }

    private LogEntry parseFallback(LogEntry.LogEntryBuilder builder, String raw) {
        // Extract level from anywhere in the message
        LogLevel level = LogLevel.INFO;
        for (LogLevel l : LogLevel.values()) {
            if (raw.toUpperCase().contains(l.name())) {
                level = l;
                break;
            }
        }

        return builder
                .logLevel(level)
                .timestamp(LocalDateTime.now())
                .parsedMessage(raw.length() > 500 ? raw.substring(0, 500) : raw)
                .latencyMs(extractLatency(raw))
                .errorCode(extractErrorCode(raw))
                .attributes(new HashMap<>())
                .build();
    }

    private LocalDateTime parseTimestamp(String ts) {
        if (ts == null)
            return LocalDateTime.now();
        for (DateTimeFormatter fmt : FORMATTERS) {
            try {
                return LocalDateTime.parse(ts.trim(), fmt);
            } catch (DateTimeParseException ignored) {
                // Try next formatter
            }
        }
        return LocalDateTime.now();
    }

    private long extractLatency(String raw) {
        Matcher m = LATENCY_PATTERN.matcher(raw);
        if (m.find()) {
            try {
                return Long.parseLong(m.group(1));
            } catch (NumberFormatException e) {
                return -1;
            }
        }
        return -1;
    }

    private String extractErrorCode(String raw) {
        Matcher m = EXCEPTION_PATTERN.matcher(raw);
        if (m.find()) {
            return m.group(1);
        }
        return null;
    }

    private Map<String, String> extractAttributes(String raw) {
        Map<String, String> attrs = new HashMap<>();
        // Extract key=value pairs
        Pattern kvPattern = Pattern.compile("(\\w+)=(\\S+)");
        Matcher m = kvPattern.matcher(raw);
        while (m.find()) {
            attrs.put(m.group(1), m.group(2));
        }
        return attrs;
    }
}
