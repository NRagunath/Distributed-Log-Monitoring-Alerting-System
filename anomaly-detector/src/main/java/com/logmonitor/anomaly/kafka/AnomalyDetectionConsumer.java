package com.logmonitor.anomaly.kafka;

import com.logmonitor.common.config.KafkaTopics;
import com.logmonitor.common.dto.AlertEvent;
import com.logmonitor.common.dto.LogEntry;
import com.logmonitor.common.enums.AlertSeverity;
import com.logmonitor.common.enums.AlertType;
import com.logmonitor.anomaly.ml.IsolationForestModel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

/**
 * Kafka consumer for 'parsed-logs' topic.
 * Runs each log entry's feature vector through the Isolation Forest model
 * and publishes an AlertEvent if the anomaly score exceeds the threshold.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AnomalyDetectionConsumer {

    @Value("${anomaly.score.threshold:0.65}")
    private double anomalyThreshold;

    private final IsolationForestModel model;
    private final KafkaTemplate<String, Object> kafkaTemplate;

    @KafkaListener(topics = KafkaTopics.PARSED_LOGS, groupId = "${spring.kafka.consumer.group-id:anomaly-detector}", containerFactory = "kafkaListenerContainerFactory")
    public void consume(@Payload LogEntry entry,
            @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
            Acknowledgment ack) {
        try {
            double[] features = entry.getFeatureVector();
            if (features == null || features.length == 0) {
                ack.acknowledge();
                return;
            }

            if (!model.isModelReady()) {
                log.debug("Model not yet trained — skipping anomaly detection for log [{}]", entry.getId());
                ack.acknowledge();
                return;
            }

            double score = model.score(features);
            log.debug("Log [{}] anomaly score: {:.4f} (threshold: {})", entry.getId(), score, anomalyThreshold);

            if (score >= anomalyThreshold) {
                AlertEvent alert = AlertEvent.builder()
                        .alertType(AlertType.ANOMALY)
                        .severity(score >= 0.85 ? AlertSeverity.CRITICAL : AlertSeverity.HIGH)
                        .serviceId(entry.getServiceId())
                        .message(String.format(
                                "Anomalous log pattern detected in service [%s] (score=%.3f, threshold=%.2f). " +
                                        "Log: %s",
                                entry.getServiceId(), score, anomalyThreshold,
                                entry.getParsedMessage() != null ? entry.getParsedMessage() : ""))
                        .triggerSource("IsolationForestModel")
                        .anomalyScore(score)
                        .sourceLogId(entry.getId())
                        .build();

                kafkaTemplate.send(KafkaTopics.ALERTS, entry.getServiceId(), alert);
                log.info("Anomaly alert published: service={}, score={:.3f}",
                        entry.getServiceId(), score);
            }

            ack.acknowledge();

        } catch (Exception e) {
            log.error("Anomaly detection failed for log [{}]: {}", entry.getId(), e.getMessage(), e);
            ack.acknowledge(); // Don't block the consumer
        }
    }
}
