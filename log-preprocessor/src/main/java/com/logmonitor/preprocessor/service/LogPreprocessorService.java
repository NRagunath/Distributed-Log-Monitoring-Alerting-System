package com.logmonitor.preprocessor.service;

import com.logmonitor.common.config.KafkaTopics;
import com.logmonitor.common.dto.LogEntry;
import com.logmonitor.common.enums.LogLevel;
import com.logmonitor.preprocessor.entity.LogEntryEntity;
import com.logmonitor.preprocessor.parser.FeatureExtractor;
import com.logmonitor.preprocessor.parser.LogParsingEngine;
import com.logmonitor.preprocessor.repository.LogEntryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * Orchestrates the parse → feature-extract → persist → forward pipeline.
 *
 * Called by {@link com.logmonitor.preprocessor.kafka.RawLogConsumer} for each
 * raw log entry.
 * Steps:
 * 1. Parse the raw message into a structured {@link LogEntry}
 * 2. Extract a 6-dimensional feature vector and attach it to the entry
 * 3. Persist the parsed entry in MySQL
 * 4. Forward the enriched {@link LogEntry} to the 'parsed-logs' Kafka topic
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LogPreprocessorService {

    private final LogParsingEngine parsingEngine;
    private final FeatureExtractor featureExtractor;
    private final LogEntryRepository logEntryRepository;
    private final KafkaTemplate<String, Object> kafkaTemplate;

    /**
     * Complete processing pipeline for one raw log entry.
     *
     * @param entry LogEntry with id, serviceId, rawMessage, timestamp set
     */
    @Transactional
    public void process(LogEntry entry) {
        try {
            // Step 1: Parse
            LogEntry parsed = parsingEngine.parse(entry);

            // Step 2: Feature extraction
            double[] features = featureExtractor.extract(parsed);
            parsed.setFeatureVector(features);

            // Step 3: Persist to MySQL
            persistToMySQL(parsed);

            // Step 4: Publish enriched entry to parsed-logs topic
            kafkaTemplate.send(KafkaTopics.PARSED_LOGS, parsed.getServiceId(), parsed);

            log.debug("Processed log [{}] service=[{}] level=[{}]",
                    parsed.getId(), parsed.getServiceId(), parsed.getLogLevel());

        } catch (Exception e) {
            log.error("Failed to process log entry [{}]: {}", entry.getId(), e.getMessage(), e);
            throw e; // Re-throw so the Kafka consumer does not ack
        }
    }

    private void persistToMySQL(LogEntry entry) {
        try {
            // Convert feature vector double[] → JSON string for TEXT column storage
            String featureVectorJson = featureVectorToJson(entry.getFeatureVector());

            LogEntryEntity entity = LogEntryEntity.builder()
                    .id(entry.getId())
                    .serviceId(entry.getServiceId())
                    .traceId(entry.getTraceId())
                    .rawMessage(entry.getRawMessage())
                    .parsedMessage(entry.getParsedMessage())
                    .logLevel(entry.getLogLevel() != null ? entry.getLogLevel().name() : LogLevel.INFO.name())
                    .threadName(entry.getThreadName())
                    .loggerName(entry.getLoggerName())
                    .exceptionClass(entry.getExceptionClass())
                    .hasStackTrace(entry.isHasStackTrace())
                    .latencyMs(entry.getLatencyMs())
                    .featureVector(featureVectorJson)
                    .logTimestamp(entry.getTimestamp() != null ? entry.getTimestamp() : LocalDateTime.now())
                    .build();

            logEntryRepository.save(entity);

        } catch (Exception e) {
            log.error("MySQL persistence failed for log [{}]: {}", entry.getId(), e.getMessage());
            // Don't swallow — rethrow so transactional rollback occurs
            throw new RuntimeException("MySQL persist failed", e);
        }
    }

    private String featureVectorToJson(double[] features) {
        if (features == null)
            return "[]";
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < features.length; i++) {
            sb.append(features[i]);
            if (i < features.length - 1)
                sb.append(",");
        }
        sb.append("]");
        return sb.toString();
    }
}
