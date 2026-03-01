package com.logmonitor.indexer.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.logmonitor.common.dto.LogEntry;
import com.logmonitor.common.enums.LogLevel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration test for the Redis caching layer (Phase 5 requirement).
 * Uses Testcontainers to spin up a real Redis instance for testing index
 * creation and retrieval.
 */
@SpringBootTest
@Testcontainers
class RedisIndexServiceIntegrationTest {

    @Container
    private static final GenericContainer<?> REDIS_CONTAINER = new GenericContainer<>(
            DockerImageName.parse("redis:7-alpine"))
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void redisProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", REDIS_CONTAINER::getHost);
        registry.add("spring.data.redis.port", () -> REDIS_CONTAINER.getMappedPort(6379));
    }

    @Autowired
    private RedisIndexService redisIndexService;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    private LogEntry testEntry;
    private final String SERVICE_ID = "test-frontend";
    private final String HOUR_BUCKET = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHH"));

    @BeforeEach
    void setUp() {
        testEntry = LogEntry.builder()
                .id("log-123")
                .serviceId(SERVICE_ID)
                .logLevel(LogLevel.ERROR)
                .rawMessage("Timeout exception")
                .timestamp(LocalDateTime.now())
                .build();
    }

    @AfterEach
    void tearDown() {
        // Clear redis after each test
        redisTemplate.getConnectionFactory().getConnection().flushDb();
    }

    @Test
    void shouldIndexLogEntryAndCreateRecentList() throws Exception {
        // Act
        redisIndexService.indexLog(testEntry);

        // Assert 1: Full JSON entry is stored in severity key
        String severityKey = "log:severity:ERROR:" + testEntry.getTimestamp().toEpochSecond(java.time.ZoneOffset.UTC);
        String savedJson = redisTemplate.opsForValue().get(severityKey);
        assertThat(savedJson).isNotNull();
        LogEntry recovered = objectMapper.readValue(savedJson, LogEntry.class);
        assertThat(recovered.getId()).isEqualTo("log-123");

        // Assert 2: Recent log ID is pushed to the service list
        String listKey = "log:service:" + SERVICE_ID + ":latest";
        List<String> recentLogs = redisIndexService.getRecentLogIds(SERVICE_ID, 10);
        assertThat(recentLogs).hasSize(1).containsExactly("log-123");
    }

    @Test
    void shouldIncrementHourlyErrorCounter() {
        // Act
        redisIndexService.indexLog(testEntry); // ERROR
        redisIndexService.indexLog(testEntry); // ERROR

        LogEntry infoLog = testEntry.toBuilder().id("log-456").logLevel(LogLevel.INFO).build();
        redisIndexService.indexLog(infoLog); // INFO (should not increment error counter)

        // Assert
        long errorCount = redisIndexService.getHourlyErrorCount(SERVICE_ID, HOUR_BUCKET);
        assertThat(errorCount).isEqualTo(2L);
    }

    @Test
    void shouldMaintainMaxRecentLogsLimit() {
        // Act: Insert 105 logs
        for (int i = 0; i < 105; i++) {
            LogEntry entry = testEntry.toBuilder().id("log-" + i).build();
            redisIndexService.indexLog(entry);
        }

        // Assert: Size should be capped at 100 via LTRIM
        List<String> recentLogs = redisIndexService.getRecentLogIds(SERVICE_ID, 150);
        assertThat(recentLogs).hasSize(100);
        // The newest log (log-104) should be first
        assertThat(recentLogs.get(0)).isEqualTo("log-104");
    }
}
