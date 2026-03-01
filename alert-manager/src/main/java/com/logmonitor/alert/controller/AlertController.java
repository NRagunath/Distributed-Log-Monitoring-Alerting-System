package com.logmonitor.alert.controller;

import com.logmonitor.alert.entity.AlertEntity;
import com.logmonitor.alert.repository.AlertRepository;
import com.logmonitor.common.enums.AlertSeverity;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Optional;

/**
 * REST endpoints for alert history management and acknowledgement.
 */
@RestController
@RequestMapping("/api/v1/alerts")
@RequiredArgsConstructor
public class AlertController {

    private final AlertRepository alertRepository;

    /**
     * Query alerts with optional filters.
     * GET /api/v1/alerts?service=X&severity=CRITICAL&page=0&size=20
     */
    @GetMapping
    public ResponseEntity<Page<AlertEntity>> getAlerts(
            @RequestParam(required = false) String service,
            @RequestParam(required = false) AlertSeverity severity,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        PageRequest pageable = PageRequest.of(page, size, Sort.by("triggeredAt").descending());

        Page<AlertEntity> result;
        if (service != null && severity != null) {
            result = alertRepository.findByServiceIdAndSeverity(service, severity, pageable);
        } else if (service != null) {
            result = alertRepository.findByServiceId(service, pageable);
        } else if (severity != null) {
            result = alertRepository.findBySeverity(severity, pageable);
        } else {
            result = alertRepository.findAll(pageable);
        }
        return ResponseEntity.ok(result);
    }

    /**
     * Fetch a specific alert by ID.
     * GET /api/v1/alerts/{id}
     */
    @GetMapping("/{id}")
    public ResponseEntity<AlertEntity> getAlert(@PathVariable String id) {
        return alertRepository.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * Acknowledge an alert.
     * POST /api/v1/alerts/{id}/acknowledge
     */
    @PostMapping("/{id}/acknowledge")
    public ResponseEntity<?> acknowledge(@PathVariable String id) {
        Optional<AlertEntity> opt = alertRepository.findById(id);
        if (opt.isEmpty())
            return ResponseEntity.notFound().build();
        AlertEntity alert = opt.get();
        alert.setAcknowledged(true);
        alertRepository.save(alert);
        return ResponseEntity.ok(Map.of("status", "ACKNOWLEDGED", "alertId", id));
    }

    /**
     * Get unacknowledged alerts (open alert queue).
     * GET /api/v1/alerts/open
     */
    @GetMapping("/open")
    public ResponseEntity<Page<AlertEntity>> getOpenAlerts(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(alertRepository.findByAcknowledgedFalse(
                PageRequest.of(page, size, Sort.by("triggeredAt").descending())));
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        return ResponseEntity.ok(Map.of("status", "UP", "service", "alert-manager"));
    }
}
