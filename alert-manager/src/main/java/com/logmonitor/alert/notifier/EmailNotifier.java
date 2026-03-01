package com.logmonitor.alert.notifier;

import com.logmonitor.common.dto.AlertEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import jakarta.mail.internet.MimeMessage;
import java.util.List;

/**
 * Sends HTML email notifications for alert events via Spring Mail
 * (JavaMailSender).
 * Configured with SMTP credentials in application.yml.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmailNotifier {

    private final JavaMailSender mailSender;

    @Value("${alert.email.from:alerts@logmonitor.io}")
    private String fromEmail;

    @Value("${alert.email.recipients:}")
    private List<String> recipients;

    @Value("${alert.email.enabled:false}")
    private boolean enabled;

    /**
     * Sends an HTML email alert. No-op if email is disabled or no recipients
     * configured.
     */
    public void send(AlertEvent alert) {
        if (!enabled || recipients == null || recipients.isEmpty()) {
            log.debug("Email notifications disabled or no recipients configured. Skipping email for alert [{}]",
                    alert.getAlertId());
            return;
        }

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(fromEmail);
            helper.setTo(recipients.toArray(new String[0]));
            helper.setSubject(String.format("[%s] Log Monitor Alert: %s in %s",
                    alert.getSeverity(), alert.getAlertType(), alert.getServiceId()));
            helper.setText(buildHtmlBody(alert), true);
            mailSender.send(message);
            log.info("Alert email sent for alertId={}, severity={}, service={}",
                    alert.getAlertId(), alert.getSeverity(), alert.getServiceId());
        } catch (Exception e) {
            log.error("Failed to send alert email for alertId={}: {}", alert.getAlertId(), e.getMessage());
        }
    }

    private String buildHtmlBody(AlertEvent alert) {
        return String.format(
                """
                        <html><body style="font-family:Arial,sans-serif;max-width:600px">
                          <div style="background:#d32f2f;color:white;padding:16px;border-radius:4px 4px 0 0">
                            <h2 style="margin:0">🚨 Log Monitor Alert</h2>
                          </div>
                          <div style="border:1px solid #ddd;padding:20px;border-radius:0 0 4px 4px">
                            <table style="width:100%%;border-collapse:collapse">
                              <tr><td style="padding:8px;font-weight:bold;width:140px">Alert ID</td><td>%s</td></tr>
                              <tr style="background:#f5f5f5"><td style="padding:8px;font-weight:bold">Severity</td><td>%s</td></tr>
                              <tr><td style="padding:8px;font-weight:bold">Type</td><td>%s</td></tr>
                              <tr style="background:#f5f5f5"><td style="padding:8px;font-weight:bold">Service</td><td>%s</td></tr>
                              <tr><td style="padding:8px;font-weight:bold">Trigger</td><td>%s</td></tr>
                              <tr style="background:#f5f5f5"><td style="padding:8px;font-weight:bold">Message</td><td>%s</td></tr>
                              <tr><td style="padding:8px;font-weight:bold">Time</td><td>%s</td></tr>
                              %s
                            </table>
                          </div>
                        </body></html>
                        """,
                alert.getAlertId(),
                alert.getSeverity(),
                alert.getAlertType(),
                alert.getServiceId(),
                alert.getTriggerSource(),
                alert.getMessage(),
                alert.getTriggeredAt(),
                alert.getAnomalyScore() != null
                        ? String.format(
                                "<tr style=\"background:#f5f5f5\"><td style=\"padding:8px;font-weight:bold\">Anomaly Score</td><td>%.3f</td></tr>",
                                alert.getAnomalyScore())
                        : "");
    }
}
