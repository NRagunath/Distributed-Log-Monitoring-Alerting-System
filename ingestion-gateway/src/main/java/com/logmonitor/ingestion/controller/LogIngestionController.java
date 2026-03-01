package com.logmonitor.ingestion.controller;

import com.logmonitor.ingestion.dto.IngestionResponse;
import com.logmonitor.ingestion.dto.RawLogRequest;
import com.logmonitor.ingestion.service.LogIngestionService;
import com.logmonitor.ingestion.service.RateLimiterService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * REST controller for log ingestion.
 * Exposes single and batch ingestion endpoints with per-service rate limiting.
 */
@Slf4j
@Validated
@RestController
@RequestMapping("/api/v1/logs")
@RequiredArgsConstructor
public class LogIngestionController {

    private static final int MAX_BATCH_SIZE = 1000;

    private final LogIngestionService ingestionService;
    private final RateLimiterService rateLimiterService;

    /**
     * Ingest a single log entry.
     * Returns 202 Accepted on success, 429 if rate limit is exceeded.
     */
    @PostMapping("/ingest")
    public ResponseEntity<?> ingestSingle(@Valid @RequestBody RawLogRequest request) {
        if (!rateLimiterService.tryConsume(request.getServiceId())) {
            log.warn("Rate limit exceeded for service: {}", request.getServiceId());
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("error", "Rate limit exceeded. Max 50,000 logs/hour per service."));
        }
        IngestionResponse response = ingestionService.ingestSingle(request);
        return ResponseEntity.accepted().body(response);
    }

    /**
     * Ingest a batch of log entries (max 1000 per request).
     * Returns 202 Accepted with count of accepted entries.
     */
    @PostMapping("/batch")
    public ResponseEntity<?> ingestBatch(@RequestBody List<@Valid RawLogRequest> requests) {
        if (requests == null || requests.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Batch must not be empty"));
        }
        if (requests.size() > MAX_BATCH_SIZE) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Batch size exceeds maximum limit of " + MAX_BATCH_SIZE));
        }

        String serviceId = requests.get(0).getServiceId();
        if (!rateLimiterService.tryConsumeBatch(serviceId, requests.size())) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("error", "Rate limit exceeded. Reduce batch frequency or size."));
        }

        int accepted = ingestionService.ingestBatch(requests);
        return ResponseEntity.accepted()
                .body(Map.of("accepted", accepted, "status", "QUEUED"));
    }

    /**
     * Health check endpoint.
     */
    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        return ResponseEntity.ok(Map.of("status", "UP", "service", "ingestion-gateway"));
    }
}
