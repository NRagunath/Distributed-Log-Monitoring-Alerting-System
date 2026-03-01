package com.logmonitor.ingestion.service;

import com.logmonitor.common.config.KafkaTopics;
import com.logmonitor.common.dto.LogEntry;
import com.logmonitor.common.enums.LogLevel;
import com.logmonitor.ingestion.dto.IngestionResponse;
import com.logmonitor.ingestion.dto.RawLogRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Core log ingestion service — enriches raw requests and publishes to Kafka.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LogIngestionService {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    public IngestionResponse ingestSingle(RawLogRequest request) {
        LogEntry logEntry = buildLogEntry(request);
        publishToKafka(logEntry);
        return IngestionResponse.builder()
                .logId(logEntry.getId())
                .status("ACCEPTED")
                .receivedAt(logEntry.getReceivedAt())
                .message("Log entry queued for processing")
                .build();
    }

    public int ingestBatch(List<RawLogRequest> requests) {
        int count = 0;
        for (RawLogRequest request : requests) {
            LogEntry logEntry = buildLogEntry(request);
            publishToKafka(logEntry);
            count++;
        }
        return count;
    }

    private LogEntry buildLogEntry(RawLogRequest request) {
        return LogEntry.builder()
                .id(UUID.randomUUID().toString())
                .serviceId(request.getServiceId())
                .rawMessage(request.getMessage())
                .logLevel(LogLevel.INFO) // pre-parse default; preprocessor will classify
                .timestamp(request.getTimestamp())
                .receivedAt(LocalDateTime.now())
                .build();
    }

    private void publishToKafka(LogEntry logEntry) {
        kafkaTemplate.send(KafkaTopics.RAW_LOGS, logEntry.getServiceId(), logEntry)
                .whenComplete((result, ex) -> {
                    if (ex != null) {
                        log.error("Failed to publish log [{}] from service [{}]: {}",
                                logEntry.getId(), logEntry.getServiceId(), ex.getMessage());
                    } else {
                        log.debug("Published log [{}] to partition [{}]",
                                logEntry.getId(),
                                result.getRecordMetadata().partition());
                    }
                });
    }
}
