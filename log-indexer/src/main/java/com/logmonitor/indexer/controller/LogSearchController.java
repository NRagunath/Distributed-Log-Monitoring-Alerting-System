package com.logmonitor.indexer.controller;

import com.logmonitor.indexer.service.RedisIndexService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * REST endpoints for searching and retrieving indexed log data.
 * Fast recent queries served from Redis; historical queries fall to MySQL (via
 * preprocessor service).
 */
@RestController
@RequestMapping("/api/v1/logs")
@RequiredArgsConstructor
public class LogSearchController {

    private final RedisIndexService redisIndexService;

    /**
     * Get the most recent log IDs for a service from Redis (sub-ms).
     * GET /api/v1/logs/recent?service=svc-test&count=20
     */
    @GetMapping("/recent")
    public ResponseEntity<List<String>> getRecentLogs(
            @RequestParam String service,
            @RequestParam(defaultValue = "20") int count) {
        List<String> ids = redisIndexService.getRecentLogIds(service, Math.min(count, 100));
        return ResponseEntity.ok(ids);
    }

    /**
     * Get error count for a service within a specific hour.
     * GET /api/v1/logs/stats?service=svc-test&hour=2024010110
     */
    @GetMapping("/stats")
    public ResponseEntity<Map<String, Object>> getHourlyStats(
            @RequestParam String service,
            @RequestParam String hour) {
        long count = redisIndexService.getHourlyErrorCount(service, hour);
        return ResponseEntity.ok(Map.of(
                "service", service,
                "hour", hour,
                "errorCount", count));
    }

    /**
     * Health check.
     */
    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        return ResponseEntity.ok(Map.of("status", "UP", "service", "log-indexer"));
    }
}
