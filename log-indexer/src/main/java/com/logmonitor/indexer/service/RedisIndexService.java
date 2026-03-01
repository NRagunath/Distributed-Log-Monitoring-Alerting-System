package com.logmonitor.indexer.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.logmonitor.common.dto.LogEntry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.format.DateTimeFormatter;

/**
 * Service for maintaining Redis secondary indexes for sub-second log retrieval.
 *
 * Index patterns:
 * log:severity:{LEVEL}:{epochSecond} → LogEntry JSON (TTL 24h)
 * log:service:{serviceId}:latest → Redis List of last 100 log IDs (LPUSH/LTRIM)
 * log:hourly:{serviceId}:{hour}:errorcount → INCR error counter per service per
 * hour (TTL 26h)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RedisIndexService {

    private static final int MAX_RECENT_LOGS = 100;
    private static final Duration LOG_TTL = Duration.ofHours(24);
    private static final Duration COUNTER_TTL = Duration.ofHours(26);
    private static final DateTimeFormatter HOUR_FMT = DateTimeFormatter.ofPattern("yyyyMMddHH");

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    /**
     * Indexes the given log entry into Redis secondary indexes.
     */
    public void index(LogEntry entry) {
        try {
            String logJson = objectMapper.writeValueAsString(entry);
            long epoch = entry.getTimestamp() != null
                    ? entry.getTimestamp().toEpochSecond(java.time.ZoneOffset.UTC)
                    : System.currentTimeMillis() / 1000;

            // Index 1: severity + timestamp key
            String severityKey = String.format("log:severity:%s:%d",
                    entry.getLogLevel().name(), epoch);
            redisTemplate.opsForValue().set(severityKey, logJson, LOG_TTL);

            // Index 2: latest log IDs per service (Redis List)
            String latestKey = "log:service:" + entry.getServiceId() + ":latest";
            redisTemplate.opsForList().leftPush(latestKey, entry.getId());
            redisTemplate.opsForList().trim(latestKey, 0, MAX_RECENT_LOGS - 1);
            redisTemplate.expire(latestKey, LOG_TTL);

            // Index 3: hourly error counter per service
            if (entry.getLogLevel() != null &&
                    entry.getLogLevel().getOrdinalValue() >= 4) { // ERROR or FATAL
                String hour = entry.getTimestamp() != null
                        ? entry.getTimestamp().format(HOUR_FMT)
                        : "unknown";
                String counterKey = "log:hourly:" + entry.getServiceId() + ":" + hour + ":errorcount";
                Long count = redisTemplate.opsForValue().increment(counterKey);
                if (count != null && count == 1) {
                    redisTemplate.expire(counterKey, COUNTER_TTL);
                }
            }

        } catch (JsonProcessingException e) {
            log.error("Failed to serialize log entry [{}] for Redis indexing: {}", entry.getId(), e.getMessage());
        } catch (Exception e) {
            log.warn("Redis indexing failed for log [{}]: {}", entry.getId(), e.getMessage());
        }
    }

    /**
     * Returns the last N log IDs for a given service from the Redis List index.
     */
    public java.util.List<String> getRecentLogIds(String serviceId, int count) {
        String key = "log:service:" + serviceId + ":latest";
        return redisTemplate.opsForList().range(key, 0, count - 1);
    }

    /**
     * Returns the error count for a service during the specified hour (format:
     * yyyyMMddHH).
     */
    public long getHourlyErrorCount(String serviceId, String hour) {
        String key = "log:hourly:" + serviceId + ":" + hour + ":errorcount";
        String val = redisTemplate.opsForValue().get(key);
        return val != null ? Long.parseLong(val) : 0L;
    }
}
