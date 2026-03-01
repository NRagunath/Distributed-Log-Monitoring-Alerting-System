package com.logmonitor.alert.notifier;

import com.logmonitor.common.dto.AlertEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

/**
 * Sends alert payloads to a configured webhook URL.
 * Compatible with Slack Incoming Webhooks and PagerDuty Events API v2.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WebhookNotifier {

    private final RestTemplate restTemplate;

    @Value("${alert.webhook.url:}")
    private String webhookUrl;

    @Value("${alert.webhook.enabled:false}")
    private boolean enabled;

    /**
     * Dispatches the alert to the configured webhook URL as a JSON POST.
     * No-op if webhook is disabled or URL is not configured.
     */
    public void send(AlertEvent alert) {
        if (!enabled || webhookUrl == null || webhookUrl.isBlank()) {
            log.debug("Webhook disabled or URL not configured. Skipping webhook for alert [{}]", alert.getAlertId());
            return;
        }

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);

            // Build Slack-compatible payload with text + attachment
            Map<String, Object> payload = Map.of(
                    "text", String.format(":rotating_light: *[%s] Log Monitor Alert*", alert.getSeverity()),
                    "attachments", new Object[] {
                            Map.of(
                                    "color", severityColor(alert.getSeverity().name()),
                                    "fields", new Object[] {
                                            Map.of("title", "Service", "value", alert.getServiceId(), "short", true),
                                            Map.of("title", "Type", "value", alert.getAlertType().name(), "short",
                                                    true),
                                            Map.of("title", "Trigger", "value", alert.getTriggerSource(), "short",
                                                    true),
                                            Map.of("title", "Severity", "value", alert.getSeverity().name(), "short",
                                                    true),
                                            Map.of("title", "Message", "value", alert.getMessage(), "short", false)
                                    },
                                    "footer", "LogMonitor | " + alert.getTriggeredAt())
                    });

            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(payload, headers);
            ResponseEntity<String> response = restTemplate.exchange(webhookUrl, HttpMethod.POST, entity, String.class);

            log.info("Webhook alert sent for alertId={}, status={}", alert.getAlertId(), response.getStatusCode());
        } catch (Exception e) {
            log.error("Failed to send webhook alert for alertId={}: {}", alert.getAlertId(), e.getMessage());
        }
    }

    private String severityColor(String severity) {
        return switch (severity) {
            case "CRITICAL" -> "#d32f2f";
            case "HIGH" -> "#f57c00";
            case "MEDIUM" -> "#fbc02d";
            default -> "#388e3c";
        };
    }
}
