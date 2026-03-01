package com.logmonitor.indexer.kafka;

import com.logmonitor.common.config.KafkaTopics;
import com.logmonitor.common.dto.LogEntry;
import com.logmonitor.indexer.service.RedisIndexService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

/**
 * Kafka consumer for 'parsed-logs' topic.
 * Writes each parsed log entry into Redis secondary indexes.
 * (MySQL persistence already handled by log-preprocessor)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LogIndexConsumer {

    private final RedisIndexService redisIndexService;

    @KafkaListener(topics = KafkaTopics.PARSED_LOGS, groupId = "${spring.kafka.consumer.group-id:log-indexer}", containerFactory = "kafkaListenerContainerFactory")
    public void consume(@Payload LogEntry entry,
            @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
            Acknowledgment ack) {
        try {
            log.debug("Indexing log [{}] from service [{}]", entry.getId(), entry.getServiceId());
            redisIndexService.index(entry);
            ack.acknowledge();
        } catch (Exception e) {
            log.error("Failed to index log [{}]: {}", entry.getId(), e.getMessage(), e);
        }
    }
}
