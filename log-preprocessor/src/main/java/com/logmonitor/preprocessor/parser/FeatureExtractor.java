package com.logmonitor.preprocessor.parser;

import com.logmonitor.common.dto.LogEntry;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Converts a parsed {@link LogEntry} into a normalized double[] feature vector
 * suitable for input into the Isolation Forest anomaly detection model.
 *
 * Feature vector layout (6 dimensions):
 * [0] logLevel ordinal (0=TRACE, 1=DEBUG, 2=INFO, 3=WARN, 4=ERROR, 5=FATAL)
 * [1] latencyMs normalized (latencyMs / 5000.0, capped at 1.0; -1 → 0)
 * [2] errorFrequency (reserved for sliding-window count, set by consumer;
 * default 0)
 * [3] hourOfDay normalized (hour / 23.0)
 * [4] hasStackTrace (1.0 if stackTrace != null, else 0.0)
 * [5] messageLength norm (length / 1000.0, capped at 1.0)
 */
@Component
public class FeatureExtractor {

    public static final int FEATURE_VECTOR_LENGTH = 6;
    private static final double MAX_LATENCY_MS = 5000.0;
    private static final double MAX_MESSAGE_LENGTH = 1000.0;

    /**
     * Extracts and normalizes a feature vector from the given parsed log entry.
     *
     * @param entry a fully parsed log entry
     * @return normalized double[] of length {@link #FEATURE_VECTOR_LENGTH}
     */
    public double[] extractFeatures(LogEntry entry) {
        double[] features = new double[FEATURE_VECTOR_LENGTH];

        // [0] Log level as ordinal (0-5)
        features[0] = entry.getLogLevel() != null
                ? (double) entry.getLogLevel().getOrdinalValue()
                : 2.0; // INFO default

        // [1] Latency normalized (0-1)
        long latency = entry.getLatencyMs();
        features[1] = latency > 0
                ? Math.min(latency / MAX_LATENCY_MS, 1.0)
                : 0.0;

        // [2] Error frequency — populated externally by sliding-window counter
        features[2] = 0.0;

        // [3] Hour of day normalized (0-1)
        LocalDateTime ts = entry.getTimestamp() != null ? entry.getTimestamp() : LocalDateTime.now();
        features[3] = ts.getHour() / 23.0;

        // [4] Has stack trace (binary)
        features[4] = (entry.getStackTrace() != null && !entry.getStackTrace().isBlank()) ? 1.0 : 0.0;

        // [5] Message length normalized
        String msg = entry.getParsedMessage() != null ? entry.getParsedMessage() : entry.getRawMessage();
        features[5] = msg != null
                ? Math.min(msg.length() / MAX_MESSAGE_LENGTH, 1.0)
                : 0.0;

        return features;
    }
}
