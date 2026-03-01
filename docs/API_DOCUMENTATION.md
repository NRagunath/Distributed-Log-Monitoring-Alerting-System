# Log Monitor — API Documentation

Complete reference for all REST endpoints exposed by the Log Monitor microservices.

**Base URLs (local Docker Compose)**

| Service | Base URL |
|---------|---------|
| Ingestion Gateway | `http://localhost:8080` |
| Log Indexer | `http://localhost:8083` |
| Anomaly Detector | `http://localhost:8084` |
| Alert Manager | `http://localhost:8085` |

> **Authentication**: Not enforced by default. In production, place services behind an API Gateway (AWS API Gateway / Kong) with JWT validation or mTLS.

---

## 1. Ingestion Gateway — `:8080`

### `POST /api/v1/logs/ingest`

Ingests a single log entry. Returns immediately after queuing to Kafka; parsing happens asynchronously.

**Rate limit**: 50,000 requests / hour per `serviceId`. Excess returns `429`.

#### Request Body

```json
{
  "serviceId":  "svc-payment",
  "message":    "2024-01-15 10:32:00 ERROR [http-nio-8080] com.payment.Service - NullPointerException [duration=3200ms]",
  "timestamp":  "2024-01-15T10:32:00",
  "traceId":    "abc-123",
  "tags": {
    "environment": "production",
    "region":      "us-east-1"
  }
}
```

| Field | Type | Required | Constraints | Description |
|-------|------|----------|-------------|-------------|
| `serviceId` | string | ✅ | max 100 chars | Unique identifier of the source service |
| `message` | string | ✅ | max 65535 chars | Raw log message (any format) |
| `timestamp` | ISO-8601 | ✅ | — | Log timestamp from source |
| `traceId` | string | ❌ | — | Optional distributed trace correlation ID |
| `tags` | object | ❌ | — | Optional key-value metadata |

#### Responses

**`202 Accepted`** — Log queued successfully.
```json
{
  "logId":      "f47ac10b-58cc-4372-a567-0e02b2c3d479",
  "status":     "ACCEPTED",
  "receivedAt": "2024-01-15T10:32:00.123",
  "message":    "Log entry queued for processing"
}
```

**`400 Bad Request`** — Validation failure.
```json
{
  "timestamp": "2024-01-15T10:32:01",
  "status": 400,
  "errors": [
    "serviceId must not be blank",
    "message must not be blank"
  ]
}
```

**`429 Too Many Requests`** — Rate limit exceeded.
```json
{
  "error": "Rate limit exceeded. Max 50,000 logs/hour per service."
}
```

---

### `POST /api/v1/logs/batch`

Ingests a batch of log entries atomically. All entries must come from the same `serviceId` for rate-limit accounting purposes (the rate check uses the first entry's `serviceId`).

**Limit**: Maximum 1,000 entries per request.

#### Request Body

```json
[
  {
    "serviceId": "svc-api",
    "message":   "2024-01-15 10:00:01 INFO [main] com.api.App - Request processed",
    "timestamp": "2024-01-15T10:00:01"
  },
  {
    "serviceId": "svc-api",
    "message":   "2024-01-15 10:00:02 WARN [main] com.api.App - Slow DB query [duration=1800ms]",
    "timestamp": "2024-01-15T10:00:02"
  }
]
```

#### Responses

**`202 Accepted`**
```json
{
  "accepted": 2,
  "status":   "QUEUED"
}
```

**`400 Bad Request`** — Empty batch or batch size > 1000.
```json
{
  "error": "Batch size exceeds maximum limit of 1000"
}
```

---

### `GET /api/v1/logs/health`

Service health check.

**`200 OK`**
```json
{ "status": "UP", "service": "ingestion-gateway" }
```

---

## 2. Log Indexer — `:8083`

### `GET /api/v1/logs/recent`

Fetches the most recent log IDs for a service from the Redis List index. Sub-millisecond response time.

#### Query Parameters

| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `service` | string | ✅ | — | Service ID to query |
| `count` | integer | ❌ | `20` | Number of IDs to return (max 100) |

#### Example

```bash
curl "http://localhost:8083/api/v1/logs/recent?service=svc-payment&count=10"
```

**`200 OK`**
```json
[
  "f47ac10b-58cc-4372-a567-0e02b2c3d479",
  "3e4a5b6c-1234-5678-9abc-def012345678",
  "..."
]
```

> **Note**: Returns log IDs only (for freshness). Use these IDs to query the full record from MySQL directly, or use the `messageId` stored in your log producer.

---

### `GET /api/v1/logs/stats`

Returns the hourly error count for a service from the Redis counter index.

#### Query Parameters

| Parameter | Type | Required | Description |
|-----------|------|----------|-------------|
| `service` | string | ✅ | Service ID |
| `hour` | string | ✅ | Hour bucket in `yyyyMMddHH` format (e.g., `2024011510`) |

#### Example

```bash
curl "http://localhost:8083/api/v1/logs/stats?service=svc-payment&hour=2024011510"
```

**`200 OK`**
```json
{
  "service":    "svc-payment",
  "hour":       "2024011510",
  "errorCount": 47
}
```

---

## 3. Anomaly Detector — `:8084`

### `GET /api/v1/anomaly/status`

Returns status of the currently active Isolation Forest model.

#### Example

```bash
curl http://localhost:8084/api/v1/anomaly/status
```

**`200 OK`** — Model not yet trained (first startup):
```json
{
  "modelReady":        false,
  "trainedOnSamples": 0,
  "trainedAt":         "never",
  "service":           "anomaly-detector"
}
```

**`200 OK`** — Model trained and ready:
```json
{
  "modelReady":        true,
  "trainedOnSamples": 18432,
  "trainedAt":         "2024-01-15T10:00:00",
  "service":           "anomaly-detector"
}
```

---

### `POST /api/v1/anomaly/retrain`

Triggers an immediate model retraining outside the hourly schedule. Useful after a new service is onboarded or after a major traffic pattern change.

The retraining runs synchronously in the request thread. Expect 20–120 seconds response time depending on dataset size.

#### Example

```bash
curl -X POST http://localhost:8084/api/v1/anomaly/retrain
```

**`200 OK`**
```json
{
  "status":  "RETRAINING_TRIGGERED",
  "message": "Model retraining initiated asynchronously."
}
```

---

## 4. Alert Manager — `:8085`

### `GET /api/v1/alerts`

Returns paginated alert history with optional filters.

#### Query Parameters

| Parameter | Type | Required | Default | Description |
|-----------|------|----------|---------|-------------|
| `service` | string | ❌ | — | Filter by source service ID |
| `severity` | enum | ❌ | — | `LOW`, `MEDIUM`, `HIGH`, `CRITICAL` |
| `page` | integer | ❌ | `0` | Page number (0-indexed) |
| `size` | integer | ❌ | `20` | Items per page (max 100) |

Results are sorted by `triggeredAt` descending (newest first).

#### Examples

```bash
# All alerts for a service
curl "http://localhost:8085/api/v1/alerts?service=svc-payment"

# CRITICAL alerts across all services
curl "http://localhost:8085/api/v1/alerts?severity=CRITICAL"

# Combined filter with pagination
curl "http://localhost:8085/api/v1/alerts?service=svc-api&severity=HIGH&page=1&size=50"
```

**`200 OK`**
```json
{
  "content": [
    {
      "id":                "a1b2c3d4-0000-0000-0000-000000000001",
      "alertType":         "RULE_BASED",
      "severity":          "CRITICAL",
      "serviceId":         "svc-payment",
      "message":           "FATAL log detected in service [svc-payment]: OutOfMemoryError",
      "triggerSource":     "FatalLogRule",
      "anomalyScore":      null,
      "thresholdViolated": "logLevel=FATAL",
      "sourceLogId":       "f47ac10b-58cc-4372-a567-0e02b2c3d479",
      "notified":          true,
      "acknowledged":      false,
      "triggeredAt":       "2024-01-15T10:32:05",
      "createdAt":         "2024-01-15T10:32:05.123"
    }
  ],
  "pageable": {
    "pageNumber": 0,
    "pageSize": 20,
    "sort": { "sorted": true, "orders": [{ "property": "triggeredAt", "direction": "DESC" }] }
  },
  "totalElements": 1,
  "totalPages": 1
}
```

---

### `GET /api/v1/alerts/{id}`

Fetches a single alert by its UUID.

#### Example

```bash
curl http://localhost:8085/api/v1/alerts/a1b2c3d4-0000-0000-0000-000000000001
```

**`200 OK`** — Returns the full `AlertEntity` JSON object (same schema as list item above).

**`404 Not Found`** — Alert not found.

---

### `POST /api/v1/alerts/{id}/acknowledge`

Marks an alert as acknowledged to remove it from the open queue. Idempotent — calling again on an already-acknowledged alert has no effect.

#### Example

```bash
curl -X POST http://localhost:8085/api/v1/alerts/a1b2c3d4-0000-0000-0000-000000000001/acknowledge
```

**`200 OK`**
```json
{
  "status":  "ACKNOWLEDGED",
  "alertId": "a1b2c3d4-0000-0000-0000-000000000001"
}
```

**`404 Not Found`** — Alert not found.

---

### `GET /api/v1/alerts/open`

Returns all unacknowledged alerts. This is the primary endpoint for an on-call team's alert queue.

#### Query Parameters

| Parameter | Type | Required | Default |
|-----------|------|----------|---------|
| `page` | integer | ❌ | `0` |
| `size` | integer | ❌ | `20` |

#### Example

```bash
curl "http://localhost:8085/api/v1/alerts/open?page=0&size=50"
```

**`200 OK`** — Same pagination structure as `GET /api/v1/alerts`.

---

## 5. Actuator Endpoints (All Services)

All services expose Spring Boot Actuator at the same paths:

| Endpoint | Description |
|----------|-------------|
| `GET /actuator/health` | Detailed health (DB, Redis, Kafka) |
| `GET /actuator/info` | App version and metadata |
| `GET /actuator/metrics` | JVM + HTTP + Kafka metrics |
| `GET /actuator/prometheus` | Prometheus-format metrics for scraping |

#### Example — Kafka consumer lag

```bash
curl http://localhost:8081/actuator/metrics/kafka.consumer.records-lag-max
```

---

## 6. Log Format Reference

The ingestion gateway accepts any log format in the `message` field. The preprocessor automatically detects and parses these patterns:

### Log4j / Logback
```
2024-01-15 10:32:00 ERROR [http-nio-8080-exec-1] com.payment.Service - Payment failed [duration=1500ms]
```

### JSON Structured
```json
{"level":"ERROR","message":"Payment failed","thread":"pool-1","logger":"com.payment.Service","timestamp":"2024-01-15T10:32:00"}
```

### Bracket-Level
```
[FATAL] 2024-01-15 10:32:00 System out of memory — halting
```

### Fallback (keyword scanning)
```
ERROR: connection timeout after 5000ms — retrying
```

### Latency Extraction Keywords
Any of: `duration=Xms`, `latency=Xms`, `elapsed=Xms`

---

## 7. Alert Payload Schema

Alerts consumed by the `alert-manager` and delivered via email/webhook:

```json
{
  "alertId":            "uuid-string",
  "alertType":          "RULE_BASED | ANOMALY | SYSTEM",
  "severity":           "LOW | MEDIUM | HIGH | CRITICAL",
  "serviceId":          "svc-payment",
  "message":            "Human-readable description",
  "triggerSource":      "FatalLogRule | ErrorBurstRule | ErrorLevelRule | HighLatencyRule | IsolationForestModel",
  "anomalyScore":       0.78,
  "thresholdViolated":  "latencyMs>2000",
  "sourceLogId":        "uuid-of-original-log",
  "triggeredAt":        "2024-01-15T10:32:05"
}
```

> `anomalyScore` is `null` for `RULE_BASED` alerts; `thresholdViolated` is `null` for `ANOMALY` alerts.
