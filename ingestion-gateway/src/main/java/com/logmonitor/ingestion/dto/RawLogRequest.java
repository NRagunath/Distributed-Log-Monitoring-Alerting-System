package com.logmonitor.ingestion.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Validated request DTO for a single log entry submitted to the ingestion
 * gateway.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RawLogRequest {

    @NotBlank(message = "serviceId must not be blank")
    @Size(max = 100, message = "serviceId must not exceed 100 characters")
    private String serviceId;

    @NotBlank(message = "message must not be blank")
    @Size(max = 65535, message = "message must not exceed 65535 characters")
    private String message;

    @NotNull(message = "timestamp must not be null")
    private LocalDateTime timestamp;

    /** Optional: caller-provided trace/correlation ID */
    private String traceId;

    /** Optional: additional metadata tags */
    private java.util.Map<String, String> tags;
}
