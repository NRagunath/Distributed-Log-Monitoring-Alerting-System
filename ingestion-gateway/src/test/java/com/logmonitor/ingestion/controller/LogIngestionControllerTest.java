package com.logmonitor.ingestion.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.logmonitor.ingestion.dto.IngestionResponse;
import com.logmonitor.ingestion.dto.RawLogRequest;
import com.logmonitor.ingestion.service.LogIngestionService;
import com.logmonitor.ingestion.service.RateLimiterService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link LogIngestionController}.
 * Uses MockMvc to test REST endpoints, Kafka publishing is mocked.
 */
@WebMvcTest(LogIngestionController.class)
class LogIngestionControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private LogIngestionService ingestionService;

    @MockBean
    private RateLimiterService rateLimiterService;

    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
    }

    private RawLogRequest validRequest() {
        return RawLogRequest.builder()
                .serviceId("svc-test")
                .message("ERROR [2024-01-01 10:00:00] NullPointerException at UserService:42")
                .timestamp(LocalDateTime.now())
                .build();
    }

    @Test
    @DisplayName("Valid single log → 202 Accepted")
    void testIngestSingle_ValidRequest_Returns202() throws Exception {
        when(rateLimiterService.tryConsume("svc-test")).thenReturn(true);
        when(ingestionService.ingestSingle(any())).thenReturn(
                IngestionResponse.builder()
                        .logId("test-uuid-123")
                        .status("ACCEPTED")
                        .receivedAt(LocalDateTime.now())
                        .message("Log entry queued for processing")
                        .build());

        mockMvc.perform(post("/api/v1/logs/ingest")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(validRequest())))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.logId").value("test-uuid-123"))
                .andExpect(jsonPath("$.status").value("ACCEPTED"));
    }

    @Test
    @DisplayName("Missing serviceId → 400 Bad Request")
    void testIngestSingle_BlankServiceId_Returns400() throws Exception {
        RawLogRequest badRequest = validRequest();
        badRequest.setServiceId("");

        mockMvc.perform(post("/api/v1/logs/ingest")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(badRequest)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Missing message → 400 Bad Request")
    void testIngestSingle_BlankMessage_Returns400() throws Exception {
        RawLogRequest badRequest = validRequest();
        badRequest.setMessage("");

        mockMvc.perform(post("/api/v1/logs/ingest")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(badRequest)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Rate limit exceeded → 429 Too Many Requests")
    void testIngestSingle_RateLimitExceeded_Returns429() throws Exception {
        when(rateLimiterService.tryConsume("svc-test")).thenReturn(false);

        mockMvc.perform(post("/api/v1/logs/ingest")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(validRequest())))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    @DisplayName("Valid batch → 202 Accepted with count")
    void testIngestBatch_ValidBatch_Returns202() throws Exception {
        List<RawLogRequest> batch = List.of(validRequest(), validRequest(), validRequest());
        when(rateLimiterService.tryConsumeBatch(eq("svc-test"), eq(3))).thenReturn(true);
        when(ingestionService.ingestBatch(anyList())).thenReturn(3);

        mockMvc.perform(post("/api/v1/logs/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(batch)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.accepted").value(3))
                .andExpect(jsonPath("$.status").value("QUEUED"));
    }

    @Test
    @DisplayName("Batch exceeding 1000 entries → 400 Bad Request")
    void testIngestBatch_ExceedsMaxSize_Returns400() throws Exception {
        List<RawLogRequest> largeBatch = new ArrayList<>();
        for (int i = 0; i < 1001; i++) {
            largeBatch.add(validRequest());
        }

        mockMvc.perform(post("/api/v1/logs/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(largeBatch)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    @DisplayName("Empty batch → 400 Bad Request")
    void testIngestBatch_EmptyBatch_Returns400() throws Exception {
        mockMvc.perform(post("/api/v1/logs/batch")
                .contentType(MediaType.APPLICATION_JSON)
                .content("[]"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Health endpoint returns UP")
    void testHealthEndpoint_ReturnsUp() throws Exception {
        mockMvc.perform(get("/api/v1/logs/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }
}
