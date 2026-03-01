# 🔍 Log Monitor — Distributed Log Monitoring & Intelligent Alerting System

A **production-grade**, cloud-native distributed system for ingesting, parsing, indexing, analyzing, and detecting anomalous behavior in high-volume application logs from 10+ containerized microservices.

[![Java](https://img.shields.io/badge/Java-17-blue)](https://adoptium.net/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.2-green)](https://spring.io/projects/spring-boot)
[![Apache Kafka](https://img.shields.io/badge/Kafka-3.x-black)](https://kafka.apache.org/)
[![MySQL](https://img.shields.io/badge/MySQL-8.0-orange)](https://www.mysql.com/)
[![Redis](https://img.shields.io/badge/Redis-7-red)](https://redis.io/)
[![Docker](https://img.shields.io/badge/Docker-Containerized-blue)](https://www.docker.com/)

## 📚 Documentation

| Document | Description |
|----------|-------------|
| [API Documentation](docs/API_DOCUMENTATION.md) | Full endpoint reference with request/response schemas and examples |
| [Deployment Guide](docs/DEPLOYMENT_GUIDE.md) | Local, staging, and AWS production deployment instructions |
| [README](README.md) | Architecture overview, quick start, and configuration reference |

---

## 📐 Architecture

```
┌─────────────────────────────────────────────────────────────────────┐
│                    Microservice Producers (10+)                     │
│           svc-api, svc-auth, svc-payment, svc-user, ...            │
└─────────────────────────▲──────────────────────────────────────────┘
                           │  REST POST /api/v1/logs/ingest
                           │
              ┌────────────┴────────────┐
              │   Ingestion Gateway     │  :8080
              │  Rate Limiting(Bucket4j)│
              │  Kafka Producer         │
              └────────────┬────────────┘
                           │ Kafka: raw-logs
                           │
              ┌────────────┴────────────┐
              │    Log Preprocessor     │  :8081
              │  Custom Parsing Engine  │
              │  Feature Extractor (6D) │
              │  → MySQL persistence    │
              └────────────┬────────────┘
                           │ Kafka: parsed-logs (fan-out)
                ┌──────────┼──────────┬──────────────────┐
                │          │          │
     ┌──────────┴──┐  ┌────┴───────┐ │ ┌────────────────┐
     │  Severity   │  │  Anomaly   │ │ │  Log Indexer   │ :8083
     │  Classifier │  │  Detector  │ │ │ MySQL + Redis  │
     │  :8082      │  │  :8084     │ │ └────────────────┘
     │  Rule Engine│  │  IsoForest │ │
     └──────┬──────┘  └──────┬─────┘ │
            │                │       │
            └────────┬───────┘       │
                     │ Kafka: alerts │
            ┌────────┴──────┐        │
            │ Alert Manager │ :8085  │
            │  Email / Hook │        │
            │  Redis Dedup  │        │
            └───────────────┘        │
                                     │
                   Redis secondary indexes ◄──┘
                   (severity keys, service lists,
                    hourly error counters)
```

---

## 🧩 Microservices

| Service | Port | Description | Key Tech |
|---------|------|-------------|----------|
| **ingestion-gateway** | 8080 | REST log ingestion + rate limiting | Spring Web, Kafka Producer, Bucket4j |
| **log-preprocessor** | 8081 | Custom parser + feature extractor + MySQL persistence | Kafka Consumer, JPA, Regex Engine |
| **severity-classifier** | 8082 | Rule-based classification + burst detection | Kafka, Redis, Chain-of-Responsibility |
| **log-indexer** | 8083 | Redis secondary indexes + search API | Kafka Consumer, Redis, Spring Data |
| **anomaly-detector** | 8084 | Isolation Forest ML pipeline + hourly retraining | Smile ML, @Scheduled, JPA |
| **alert-manager** | 8085 | Email + webhook dispatch with Redis deduplication | Spring Mail, RestTemplate, JPA |

---

## 🤖 ML Anomaly Detection Pipeline

The **Isolation Forest** algorithm (via [Smile ML](https://haifengl.github.io/)) detects behavioral deviations by partitioning data in random trees — anomalous points are isolated in fewer partitions, resulting in a higher score.

### Feature Vector (6 dimensions)

| Index | Feature | Range | Description |
|-------|---------|-------|-------------|
| 0 | `logLevel` | 0–5 | Ordinal severity (TRACE→FATAL) |
| 1 | `latencyMs` | 0–1 | Normalized by 5000ms max |
| 2 | `errorFrequency` | 0–1 | Sliding window error rate |
| 3 | `hourOfDay` | 0–1 | Normalized (0–23) |
| 4 | `hasStackTrace` | 0 or 1 | Binary |
| 5 | `messageLength` | 0–1 | Normalized by 1000 chars |

### Training Cycle
```
Every hour (@Scheduled, configurable via cron):
  1. Fetch last 48h feature vectors from MySQL (up to 50,000 rows)
  2. Z-score normalize across all 6 dimensions
  3. Train new IsolationForest (100 trees, subsample=256)
  4. Atomic model swap via AtomicReference (zero downtime)
  5. Persist model to disk for restart recovery
```

### Anomaly Threshold
- Score ≥ 0.65 → `HIGH` severity alert
- Score ≥ 0.85 → `CRITICAL` severity alert

---

## 🚨 Alert Classification Rules

| Rule | Condition | Severity |
|------|-----------|----------|
| `FatalLogRule` | `logLevel == FATAL` | CRITICAL |
| `ErrorBurstRule` | > 10 ERRORs from same service in 60s (Redis sliding window) | CRITICAL |
| `ErrorLevelRule` | `logLevel == ERROR` | HIGH |
| `HighLatencyRule` | `latencyMs > 2000ms` (configurable) | HIGH |
| `IsolationForest` | anomaly score ≥ 0.65 | HIGH / CRITICAL |

All thresholds are configurable via `application.yml` or environment variables.

---

## ⚡ Redis Caching Architecture

Three distinct index patterns for sub-second retrieval:

```
# 1. Severity + timestamp composite index (TTL 24h)
log:severity:{LEVEL}:{epochSecond}  →  LogEntry JSON

# 2. Per-service latest log IDs (Redis List, LPUSH/LTRIM to last 100)
log:service:{serviceId}:latest  →  [logId1, logId2, ...]

# 3. Hourly ERROR counter per service (TTL 26h)
log:hourly:{serviceId}:{yyyyMMddHH}:errorcount  →  count

# 4. Alert deduplication fingerprint (TTL 5 min)
alert:dedup:{serviceId}:{alertType}:{triggerSource}  →  alertId
```

---

## 🚀 Quick Start

### Prerequisites
- Docker 24+ and Docker Compose v2+
- Java 17+ and Maven 3.9+ (for local development only)

### 1. Clone and start the full stack

```bash
git clone https://github.com/your-org/log-monitor.git
cd log-monitor
docker-compose up -d
```

### 2. Verify all services are healthy

```bash
docker-compose ps
# All services should show status: healthy
```

### 3. Send a test log

```bash
curl -X POST http://localhost:8080/api/v1/logs/ingest \
  -H "Content-Type: application/json" \
  -d '{
    "serviceId": "svc-payment",
    "message": "2024-01-01 10:00:00 ERROR [http-nio] com.payment.Service - NullPointerException [duration=3500ms]",
    "timestamp": "2024-01-01T10:00:00"
  }'
# Returns: {"logId":"<uuid>","status":"ACCEPTED","receivedAt":"..."}
```

### 4. Send a batch of logs

```bash
curl -X POST http://localhost:8080/api/v1/logs/batch \
  -H "Content-Type: application/json" \
  -d '[
    {"serviceId":"svc-api","message":"2024-01-01 10:00:01 INFO [main] com.api.App - Request processed","timestamp":"2024-01-01T10:00:01"},
    {"serviceId":"svc-api","message":"2024-01-01 10:00:02 WARN [main] com.api.App - High memory usage","timestamp":"2024-01-01T10:00:02"}
  ]'
```

### 5. Check recent logs via Redis (sub-ms)

```bash
curl "http://localhost:8083/api/v1/logs/recent?service=svc-payment&count=10"
```

### 6. Query alerts

```bash
# All open alerts
curl http://localhost:8085/api/v1/alerts/open

# CRITICAL alerts only
curl "http://localhost:8085/api/v1/alerts?severity=CRITICAL"

# Filter by service
curl "http://localhost:8085/api/v1/alerts?service=svc-payment&severity=HIGH"

# Acknowledge an alert
curl -X POST http://localhost:8085/api/v1/alerts/{alertId}/acknowledge
```

### 7. Check ML model status

```bash
curl http://localhost:8084/api/v1/anomaly/status
# {"modelReady":false,"trainedOnSamples":0,"trainedAt":"never","service":"anomaly-detector"}
```

---

## 📡 API Reference

### Ingestion Gateway (port 8080)

| Method | Path | Description |
|--------|------|-------------|
| `POST` | `/api/v1/logs/ingest` | Ingest single log entry |
| `POST` | `/api/v1/logs/batch` | Ingest batch (max 1000) |
| `GET` | `/api/v1/logs/health` | Health check |

### Log Indexer (port 8083)

| Method | Path | Description |
|--------|------|-------------|
| `GET` | `/api/v1/logs/recent?service=X&count=20` | Latest log IDs from Redis |
| `GET` | `/api/v1/logs/stats?service=X&hour=2024010110` | Hourly error count |

### Anomaly Detector (port 8084)

| Method | Path | Description |
|--------|------|-------------|
| `GET` | `/api/v1/anomaly/status` | Model training status |
| `POST` | `/api/v1/anomaly/retrain` | Trigger manual retraining |

### Alert Manager (port 8085)

| Method | Path | Description |
|--------|------|-------------|
| `GET` | `/api/v1/alerts` | List alerts (filter: service, severity, page) |
| `GET` | `/api/v1/alerts/{id}` | Get alert by ID |
| `POST` | `/api/v1/alerts/{id}/acknowledge` | Acknowledge alert |
| `GET` | `/api/v1/alerts/open` | Unacknowledged alert queue |

---

## 🔧 Configuration Reference

### Enable Email Alerts
```yaml
# alert-manager/src/main/resources/application.yml
alert:
  email:
    enabled: true
    from: alerts@yourcompany.com
    recipients: oncall@yourcompany.com,team@yourcompany.com
spring:
  mail:
    host: smtp.gmail.com
    username: your-email@gmail.com
    password: your-app-password   # Use App Password, not account password
```

Or via environment variables (recommended for Docker):
```bash
ALERT_EMAIL_ENABLED=true
ALERT_EMAIL_FROM=alerts@yourcompany.com
ALERT_EMAIL_RECIPIENTS=oncall@yourcompany.com
SMTP_HOST=smtp.gmail.com
SMTP_USERNAME=your-email@gmail.com
SMTP_PASSWORD=your-app-password
```

### Enable Webhook Alerts (Slack/PagerDuty)
```bash
ALERT_WEBHOOK_ENABLED=true
ALERT_WEBHOOK_URL=https://hooks.slack.com/services/T.../B.../...
```

### Tune Classification Thresholds
```yaml
# severity-classifier/src/main/resources/application.yml
classifier:
  rules:
    latency:
      threshold-ms: 2000       # Alert when latency > 2s
    error-burst:
      threshold: 10            # Alert after 10 ERRORs
      window-seconds: 60       # Within 60 seconds

# anomaly-detector/src/main/resources/application.yml
anomaly:
  score:
    threshold: 0.65            # Anomaly score cutoff
  training:
    lookback-hours: 48         # Training data window
    cron: "0 0 * * * *"       # Retrain every hour
```

---

## 🧪 Running Tests

```bash
# All testable modules
mvn test -pl ingestion-gateway,log-preprocessor,severity-classifier

# Individual modules
mvn test -pl ingestion-gateway        # 7 controller tests
mvn test -pl log-preprocessor         # 14 parser + feature tests
mvn test -pl severity-classifier       # 12 rule engine tests
```

**Total: 33 unit tests** covering:
- REST endpoint validation + HTTP status codes
- Rate limiting (token bucket enforcement)
- Batch size boundary enforcement
- Log4j / JSON / bracket-level / fallback parsing
- Feature vector dimension and value ranges
- All 4 classification rules (FATAL, ERROR, Latency, ErrorBurst)
- Multi-rule scenarios (multiple alerts per log entry)

---

## 🏗️ Project Structure

```
log-monitor/
├── pom.xml                         ← Parent Maven POM (BOM + module list)
├── common/                         ← Shared DTOs, enums, Kafka topic constants
│   └── src/main/java/com/logmonitor/common/
│       ├── dto/    (LogEntry.java, AlertEvent.java)
│       ├── enums/  (LogLevel, AlertType, AlertSeverity)
│       └── config/ (KafkaTopics.java)
│
├── ingestion-gateway/              ← :8080 — REST + rate limiting + Kafka producer
├── log-preprocessor/               ← :8081 — Parsing engine + feature extraction + MySQL
├── severity-classifier/            ← :8082 — Rule engine + Redis burst detection
├── log-indexer/                    ← :8083 — Redis caching + search API
├── anomaly-detector/               ← :8084 — Isolation Forest ML + hourly retraining
├── alert-manager/                  ← :8085 — Email/webhook dispatch + deduplication
│
├── docker-compose.yml              ← Full local dev stack
├── infrastructure/
│   └── init.sql                    ← MySQL initialization
└── .github/workflows/
    └── ci.yml                      ← GitHub Actions: test + ECR build/push
```

---

## ☁️ AWS Deployment

### ECR Setup
```bash
# Create ECR repositories for each service
for svc in ingestion-gateway log-preprocessor severity-classifier log-indexer anomaly-detector alert-manager; do
  aws ecr create-repository --repository-name logmonitor-$svc --region us-east-1
done
```

### GitHub Secrets Required
| Secret | Description |
|--------|-------------|
| `AWS_ACCOUNT_ID` | Your 12-digit AWS account ID |
| `AWS_ACCESS_KEY_ID` | IAM user access key with ECR push permissions |
| `AWS_SECRET_ACCESS_KEY` | Corresponding IAM secret key |

### Production Recommendations
- Use **Amazon RDS** (MySQL 8.0 Multi-AZ) instead of containerized MySQL
- Use **Amazon ElastiCache** (Redis cluster) instead of containerized Redis
- Use **Amazon MSK** (Managed Kafka) instead of containerized Kafka
- Deploy microservices on **ECS Fargate** or **EKS** for auto-scaling
- Use **AWS Secrets Manager** for all credentials (SMTP, webhook URLs)
- Configure **CloudWatch** for log aggregation and alarm integration

---

## 📊 Performance Characteristics

| Metric | Target | Design Choice |
|--------|--------|---------------|
| Ingestion throughput | 50,000 logs/hour per service | Kafka batching + snappy compression |
| Log retrieval latency | < 5ms (recent) | Redis List index |
| Full-text search | < 500ms | MySQL indexed queries |
| Alert delivery | < 30s end-to-end | Kafka consumer + synchronous dispatch |
| Model inference | < 1ms | In-memory AtomicReference model |
| Model retraining | Hourly, ~2–5 min | Background @Scheduled thread |

---

## 📄 License

MIT License — see [LICENSE](LICENSE) for details.

---

> **Built with** Java 17 · Spring Boot 3.2 · Apache Kafka · MySQL 8 · Redis 7 · Smile ML · Docker · GitHub Actions
