package com.logmonitor.alert.kafka;

import com.logmonitor.alert.entity.AlertEntity;
import com.logmonitor.alert.notifier.EmailNotifier;
import com.logmonitor.alert.notifier.WebhookNotifier;
import com.logmonitor.alert.repository.AlertRepository;
import com.logmonitor.common.config.KafkaTopics;
import com.logmonitor.common.dto.AlertEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Kafka consumer for the 'alerts' topic.
 * Applies Redis-based deduplication (SETNX with 5-minute TTL) before
 * dispatching
 * to email and webhook notifiers to prevent alert storms.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AlertConsumer {

    @Value("${alert.deduplication.ttl-minutes:5}")
    private int dedupTtlMinutes;

    private final StringRedisTemplate redisTemplate;
    private final EmailNotifier emailNotifier;
    private final WebhookNotifier webhookNotifier;
    private final AlertRepository alertRepository;

    @KafkaListener(topics = KafkaTopics.ALERTS, groupId = "${spring.kafka.consumer.group-id:alert-manager}", containerFactory = "kafkaListenerContainerFactory")
    public void consume(@Payload AlertEvent alert,
            @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
            Acknowledgment ack) {
        try {
            log.info("Received alert: id={}, type={}, severity={}, service={}",
                    alert.getAlertId(), alert.getAlertType(), alert.getSeverity(), alert.getServiceId());

            // ** Deduplication via Redis SETNX **
            // If a key already exists for this fingerprint → duplicate, skip notification
            String dedupKey = "alert:dedup:" + alert.getDeduplicationKey();
            Boolean isNew = redisTemplate.opsForValue()
                    .setIfAbsent(dedupKey, alert.getAlertId(), Duration.ofMinutes(dedupTtlMinutes));

            if (Boolean.FALSE.equals(isNew)) {
                log.info("Duplicate alert suppressed (key={}). AlertId={}", dedupKey, alert.getAlertId());
                ack.acknowledge();
                return;
            }

            // Persist to MySQL
            persist(alert, true);

            // Dispatch notifications
            emailNotifier.send(alert);
            webhookNotifier.send(alert);

            ack.acknowledge();

        } catch (Exception e) {
            log.error("Failed to process alert [{}]: {}", alert.getAlertId(), e.getMessage(), e);
            // Still acknowledge to prevent infinitely blocking the consumer
            ack.acknowledge();
        }
    }

    private void persist(AlertEvent alert, boolean notified) {
        try {
            AlertEntity entity = AlertEntity.builder()
                    .id(alert.getAlertId())
                    .alertType(alert.getAlertType())
                    .severity(alert.getSeverity())
                    .serviceId(alert.getServiceId())
                    .message(alert.getMessage())
                    .triggerSource(alert.getTriggerSource())
                    .anomalyScore(alert.getAnomalyScore())
                    .thresholdViolated(alert.getThresholdViolated())
                    .sourceLogId(alert.getSourceLogId())
                    .notified(notified)
                    .triggeredAt(alert.getTriggeredAt())
                    .build();
            alertRepository.save(entity);
        } catch (Exception e) {
            log.error("Failed to persist alert [{}]: {}", alert.getAlertId(), e.getMessage());
        }
    }
}
