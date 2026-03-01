package com.logmonitor.classifier.kafka;

import com.logmonitor.common.config.KafkaTopics;
import com.logmonitor.common.dto.AlertEvent;
import com.logmonitor.common.dto.LogEntry;
import com.logmonitor.classifier.rules.RuleEngine;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Kafka consumer for 'parsed-logs' topic.
 * Runs each parsed log entry through the RuleEngine and
 * publishes any generated alerts to the 'alerts' topic.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ParsedLogConsumer {

    private final RuleEngine ruleEngine;
    private final KafkaTemplate<String, Object> kafkaTemplate;

    @KafkaListener(topics = KafkaTopics.PARSED_LOGS, groupId = "${spring.kafka.consumer.group-id:severity-classifier}", containerFactory = "kafkaListenerContainerFactory")
    public void consume(@Payload LogEntry entry,
            @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
            Acknowledgment ack) {
        try {
            log.debug("Classifying log [{}] from service [{}]", entry.getId(), entry.getServiceId());

            List<AlertEvent> alerts = ruleEngine.evaluate(entry);

            for (AlertEvent alert : alerts) {
                kafkaTemplate.send(KafkaTopics.ALERTS, alert.getServiceId(), alert);
                log.info("Alert generated: type={}, severity={}, service={}, trigger={}",
                        alert.getAlertType(), alert.getSeverity(),
                        alert.getServiceId(), alert.getTriggerSource());
            }

            ack.acknowledge();

        } catch (Exception e) {
            log.error("Failed to classify log [{}]: {}", entry.getId(), e.getMessage(), e);
        }
    }
}
