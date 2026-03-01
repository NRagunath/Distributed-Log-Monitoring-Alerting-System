package com.logmonitor.preprocessor.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.logmonitor.common.config.KafkaTopics;
import com.logmonitor.common.dto.LogEntry;
import com.logmonitor.preprocessor.entity.LogEntryEntity;
import com.logmonitor.preprocessor.parser.FeatureExtractor;
import com.logmonitor.preprocessor.parser.LogParsingEngine;
import com.logmonitor.preprocessor.repository.LogEntryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

/**
 * Kafka consumer for the 'raw-logs' topic.
 * Parses, feature-extracts, persists to MySQL, and forwards to 'parsed-logs'.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RawLogConsumer {

    private final LogParsingEngine parsingEngine;
    private final FeatureExtractor featureExtractor;
    private final LogEntryRepository logEntryRepository;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = KafkaTopics.RAW_LOGS, groupId = "${spring.kafka.consumer.group-id:log-preprocessor}", containerFactory = "kafkaListenerContainerFactory")
    public void consume(@Payload LogEntry rawEntry,
            @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
            Acknowledgment ack) {
        try {
            log.debug("Received raw log [{}] from service [{}] on partition [{}]",
                    rawEntry.getId(), rawEntry.getServiceId(), partition);

            // 1. Parse raw message into structured fields
            LogEntry parsed = parsingEngine.parse(rawEntry);

            // 2. Extract feature vector
            double[] features = featureExtractor.extractFeatures(parsed);
            parsed = parsed.toBuilder().featureVector(features).build();

            // 3. Persist to MySQL
            persist(parsed, features);

            // 4. Forward to parsed-logs topic for classification and anomaly detection
            kafkaTemplate.send(KafkaTopics.PARSED_LOGS, parsed.getServiceId(), parsed);

            // 5. Acknowledge message only after successful processing
            ack.acknowledge();

        } catch (Exception e) {
            log.error("Failed to process log [{}]: {}", rawEntry.getId(), e.getMessage(), e);
            // Do not ack — will be retried or moved to DLT
        }
    }

    private void persist(LogEntry entry, double[] features) {
        try {
            String featureJson = objectMapper.writeValueAsString(features);
            LogEntryEntity entity = LogEntryEntity.builder()
                    .id(entry.getId())
                    .serviceId(entry.getServiceId())
                    .rawMessage(entry.getRawMessage())
                    .parsedMessage(entry.getParsedMessage())
                    .logLevel(entry.getLogLevel())
                    .latencyMs(entry.getLatencyMs())
                    .threadName(entry.getThreadName())
                    .className(entry.getClassName())
                    .errorCode(entry.getErrorCode())
                    .stackTrace(entry.getStackTrace())
                    .featureVector(featureJson)
                    .timestamp(entry.getTimestamp())
                    .receivedAt(entry.getReceivedAt())
                    .build();
            logEntryRepository.save(entity);
        } catch (Exception e) {
            log.error("Failed to persist log [{}] to MySQL: {}", entry.getId(), e.getMessage());
        }
    }
}
