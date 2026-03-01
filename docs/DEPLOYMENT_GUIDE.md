# Log Monitor — Deployment Guide

Comprehensive guide for running Log Monitor in local development, staging, and production (AWS).

---

## Table of Contents

1. [Prerequisites](#1-prerequisites)
2. [Local Development (Docker Compose)](#2-local-development)
3. [Configuration Reference](#3-configuration-reference)
4. [Building from Source](#4-building-from-source)
5. [AWS Production Deployment](#5-aws-production-deployment)
6. [Scaling Guide](#6-scaling-guide)
7. [Monitoring & Observability](#7-monitoring--observability)
8. [Troubleshooting](#8-troubleshooting)

---

## 1. Prerequisites

### Local Development
| Tool | Minimum Version | Install |
|------|-----------------|---------|
| Docker Desktop | 24.0 | [docker.com](https://docs.docker.com/get-docker/) |
| Docker Compose | v2.20 | Included with Docker Desktop |
| Java JDK | 17 | [adoptium.net](https://adoptium.net/) |
| Maven | 3.9 | [maven.apache.org](https://maven.apache.org/) |

### AWS Production
| Tool | Purpose |
|------|---------|
| AWS CLI v2 | ECR, ECS/EKS operations |
| kubectl | Kubernetes cluster management |
| Terraform (optional) | Infrastructure as Code |

---

## 2. Local Development

### 2.1 Quick Start (All Services)

```bash
# Clone repository
git clone https://github.com/your-org/log-monitor.git
cd log-monitor

# Start the complete stack (MySQL + Redis + Kafka + 6 services)
docker-compose up -d

# Watch startup logs
docker-compose logs -f --tail=50

# Verify all services are healthy (takes ~90 seconds for full readiness)
docker-compose ps
```

Expected healthy output:
```
NAME                              STATUS          PORTS
logmonitor-mysql                  healthy         0.0.0.0:3306->3306/tcp
logmonitor-redis                  healthy         0.0.0.0:6379->6379/tcp
logmonitor-zookeeper              healthy         2181/tcp
logmonitor-kafka                  healthy         0.0.0.0:9092->9092/tcp
logmonitor-ingestion-gateway      healthy         0.0.0.0:8080->8080/tcp
logmonitor-log-preprocessor       healthy         0.0.0.0:8081->8081/tcp
logmonitor-severity-classifier    healthy         0.0.0.0:8082->8082/tcp
logmonitor-log-indexer            healthy         0.0.0.0:8083->8083/tcp
logmonitor-anomaly-detector       healthy         0.0.0.0:8084->8084/tcp
logmonitor-alert-manager          healthy         0.0.0.0:8085->8085/tcp
```

### 2.2 Start Infrastructure Only (for running services locally without Docker)

```bash
# Start only MySQL, Redis, Kafka, Zookeeper
docker-compose up -d mysql redis zookeeper kafka

# Run a single service locally with hot-reload
cd ingestion-gateway
mvn spring-boot:run
```

### 2.3 Smoke Test

```bash
# 1. Ingest a single log
curl -X POST http://localhost:8080/api/v1/logs/ingest \
  -H "Content-Type: application/json" \
  -d '{
    "serviceId": "svc-test",
    "message": "2024-01-15 10:00:00 ERROR [main] com.test.App - NullPointerException [duration=3500ms]",
    "timestamp": "2024-01-15T10:00:00"
  }'

# 2. Ingest a FATAL log to trigger CRITICAL alert
curl -X POST http://localhost:8080/api/v1/logs/ingest \
  -H "Content-Type: application/json" \
  -d '{
    "serviceId": "svc-test",
    "message": "[FATAL] 2024-01-15 10:00:01 Out of memory — halting JVM",
    "timestamp": "2024-01-15T10:00:01"
  }'

# 3. Wait ~5 seconds for async processing, then check alerts
curl "http://localhost:8085/api/v1/alerts/open"

# 4. Check Redis recent logs (sub-ms)
curl "http://localhost:8083/api/v1/logs/recent?service=svc-test"

# 5. Check anomaly model status
curl http://localhost:8084/api/v1/anomaly/status
```

### 2.4 Simulate Error Burst (>10 ERRORs in 60s → CRITICAL)

```bash
for i in $(seq 1 12); do
  curl -s -X POST http://localhost:8080/api/v1/logs/ingest \
    -H "Content-Type: application/json" \
    -d "{\"serviceId\":\"svc-burst\",\"message\":\"[ERROR] 2024-01-15 10:00:0${i} Database timeout\",\"timestamp\":\"2024-01-15T10:00:0${i}\"}" \
    > /dev/null
  echo "Sent log $i"
  sleep 2
done
# After ~12 logs, check alerts — should see ErrorBurstRule CRITICAL alert
curl "http://localhost:8085/api/v1/alerts?service=svc-burst&severity=CRITICAL"
```

### 2.5 Teardown

```bash
# Stop all services (keep volumes)
docker-compose stop

# Full teardown including data volumes
docker-compose down -v
```

---

## 3. Configuration Reference

### 3.1 Environment Variables

All microservices support environment-variable overrides for every `application.yml` property.

#### Common (All Services)
| Variable | Default | Description |
|----------|---------|-------------|
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` | Kafka broker address(es) |
| `MYSQL_HOST` | `localhost` | MySQL hostname |
| `MYSQL_PORT` | `3306` | MySQL port |
| `MYSQL_DB` | `logmonitor` | Database name |
| `MYSQL_USER` | `loguser` | MySQL username |
| `MYSQL_PASSWORD` | `logpassword` | MySQL password |
| `REDIS_HOST` | `localhost` | Redis hostname |
| `REDIS_PORT` | `6379` | Redis port |
| `REDIS_PASSWORD` | *(empty)* | Redis AUTH password |

#### Severity Classifier
| Variable | Default | Description |
|----------|---------|-------------|
| `CLASSIFIER_LATENCY_THRESHOLD` | — | Set via `application.yml`: `classifier.rules.latency.threshold-ms: 2000` |
| `CLASSIFIER_BURST_THRESHOLD` | — | `classifier.rules.error-burst.threshold: 10` |
| `CLASSIFIER_BURST_WINDOW` | — | `classifier.rules.error-burst.window-seconds: 60` |

#### Anomaly Detector
| Variable | Default | Description |
|----------|---------|-------------|
| `MODEL_SAVE_PATH` | `/tmp/isolation-forest.model` | Path for persisted model file |

> To set via env in Docker/Kubernetes, Spring uses relaxed binding: `ANOMALY_SCORE_THRESHOLD=0.65` maps to `anomaly.score.threshold`.

#### Alert Manager
| Variable | Default | Description |
|----------|---------|-------------|
| `ALERT_EMAIL_ENABLED` | `false` | Enable email notifications |
| `ALERT_EMAIL_FROM` | `alerts@logmonitor.io` | Sender address |
| `ALERT_EMAIL_RECIPIENTS` | *(empty)* | Comma-separated recipient emails |
| `SMTP_HOST` | `smtp.gmail.com` | SMTP server hostname |
| `SMTP_PORT` | `587` | SMTP port (587=STARTTLS, 465=SSL) |
| `SMTP_USERNAME` | *(empty)* | SMTP auth username |
| `SMTP_PASSWORD` | *(empty)* | SMTP password / App Password |
| `ALERT_WEBHOOK_ENABLED` | `false` | Enable webhook notifications |
| `ALERT_WEBHOOK_URL` | *(empty)* | Slack/PagerDuty webhook URL |

### 3.2 Gmail App Password Setup

1. Go to Google Account → Security → 2-Step Verification → App Passwords
2. Generate password for "Mail" app
3. Use as `SMTP_PASSWORD` (16-char token, **not** your Google account password)

### 3.3 Slack Webhook Setup

1. Go to `api.slack.com/apps` → Create App → Incoming Webhooks → Add New Webhook
2. Select your channel → Copy Webhook URL
3. Set `ALERT_WEBHOOK_URL=https://hooks.slack.com/services/T.../B.../...`
4. Set `ALERT_WEBHOOK_ENABLED=true`

---

## 4. Building from Source

### 4.1 Build All Modules

```bash
cd log-monitor

# Build all modules and run unit tests
mvn clean verify

# Build without tests (faster)
mvn clean package -DskipTests
```

### 4.2 Build Single Service JAR

```bash
# First build the shared common library
mvn -pl common install -DskipTests

# Then build the specific service
mvn -pl ingestion-gateway package -DskipTests
# JAR at: ingestion-gateway/target/ingestion-gateway-1.0.0.jar
```

### 4.3 Build Docker Images

```bash
# Individual service image
docker build -f ingestion-gateway/Dockerfile -t logmonitor-ingestion-gateway:latest .

# All services at once (using Docker Compose)
docker-compose build

# Build with no cache (for CI clean builds)
docker-compose build --no-cache
```

### 4.4 Run Unit Tests

```bash
# All testable modules
mvn test -pl ingestion-gateway,log-preprocessor,severity-classifier

# One module with verbose output
mvn test -pl log-preprocessor -Dsurefire.failIfNoSpecifiedTests=false

# Generate HTML test reports
mvn test -pl ingestion-gateway,log-preprocessor,severity-classifier surefire-report:report
# Reports at: {module}/target/site/surefire-report.html
```

---

## 5. AWS Production Deployment

### 5.1 Architecture Overview

```
Internet
    │
    ▼
[ALB — Application Load Balancer]
    │ Routes /api/v1/logs/* → Target Group: ingestion-gateway
    │ Routes /api/v1/alerts/* → Target Group: alert-manager
    │ Routes /api/v1/anomaly/* → Target Group: anomaly-detector
    │ Routes /api/v1/logs/recent → Target Group: log-indexer
    │
    ▼
[ECS Fargate — private subnet]
    ├── ingestion-gateway  (2 tasks, 2 vCPU / 4 GB)
    ├── log-preprocessor   (3 tasks, 2 vCPU / 4 GB)
    ├── severity-classifier(2 tasks, 1 vCPU / 2 GB)
    ├── log-indexer        (2 tasks, 1 vCPU / 2 GB)
    ├── anomaly-detector   (1 task,  2 vCPU / 8 GB)  ← ML needs more memory
    └── alert-manager      (2 tasks, 1 vCPU / 2 GB)
    │
    ▼
[Managed Services — private subnet]
    ├── Amazon RDS (MySQL 8.0 Multi-AZ, db.r6g.large)
    ├── Amazon ElastiCache (Redis 7 Cluster Mode Disabled, cache.r6g.large)
    └── Amazon MSK (Kafka 3.x, 3 brokers, kafka.m5.large)
```

### 5.2 Step-by-Step AWS Setup

#### Step 1: Create ECR Repositories

```bash
export AWS_REGION=us-east-1
export AWS_ACCOUNT_ID=$(aws sts get-caller-identity --query Account --output text)

for svc in ingestion-gateway log-preprocessor severity-classifier log-indexer anomaly-detector alert-manager; do
  aws ecr create-repository \
    --repository-name logmonitor-$svc \
    --image-scanning-configuration scanOnPush=true \
    --region $AWS_REGION
  echo "Created ECR repo for: $svc"
done
```

#### Step 2: Push Docker Images to ECR

```bash
# Login to ECR
aws ecr get-login-password --region $AWS_REGION | \
  docker login --username AWS --password-stdin $AWS_ACCOUNT_ID.dkr.ecr.$AWS_REGION.amazonaws.com

# Build and push all services
TAG=$(git rev-parse --short HEAD)
for svc in ingestion-gateway log-preprocessor severity-classifier log-indexer anomaly-detector alert-manager; do
  IMAGE=$AWS_ACCOUNT_ID.dkr.ecr.$AWS_REGION.amazonaws.com/logmonitor-$svc
  docker build -f $svc/Dockerfile -t $IMAGE:$TAG -t $IMAGE:latest .
  docker push $IMAGE:$TAG
  docker push $IMAGE:latest
  echo "Pushed: $svc"
done
```

#### Step 3: Provision Managed Services (RDS + ElastiCache + MSK)

```bash
# Create VPC subnets, security groups first (standard AWS setup)
# Then provision:

# RDS MySQL 8.0
aws rds create-db-instance \
  --db-instance-identifier logmonitor-mysql \
  --db-instance-class db.r6g.large \
  --engine mysql \
  --engine-version 8.0 \
  --master-username loguser \
  --master-user-password "<STRONG_PASSWORD>" \
  --db-name logmonitor \
  --multi-az \
  --storage-type gp3 \
  --allocated-storage 100 \
  --vpc-security-group-ids sg-xxxxxx \
  --db-subnet-group-name logmonitor-subnet-group \
  --backup-retention-period 7

# ElastiCache Redis 7
aws elasticache create-cache-cluster \
  --cache-cluster-id logmonitor-redis \
  --engine redis \
  --engine-version 7.0 \
  --cache-node-type cache.r6g.large \
  --num-cache-nodes 1 \
  --security-group-ids sg-xxxxxx \
  --cache-subnet-group-name logmonitor-subnet-group

# Amazon MSK — use console or terraform for full configuration
```

#### Step 4: Create ECS Task Definitions

Create one task definition per service. Example for `ingestion-gateway`:

```json
{
  "family": "logmonitor-ingestion-gateway",
  "networkMode": "awsvpc",
  "requiresCompatibilities": ["FARGATE"],
  "cpu": "2048",
  "memory": "4096",
  "executionRoleArn": "arn:aws:iam::ACCOUNT:role/ecsTaskExecutionRole",
  "containerDefinitions": [
    {
      "name": "ingestion-gateway",
      "image": "ACCOUNT.dkr.ecr.us-east-1.amazonaws.com/logmonitor-ingestion-gateway:latest",
      "portMappings": [{ "containerPort": 8080, "protocol": "tcp" }],
      "environment": [
        { "name": "KAFKA_BOOTSTRAP_SERVERS", "value": "b-1.logmonitor.xxxxx.kafka.us-east-1.amazonaws.com:9092" }
      ],
      "logConfiguration": {
        "logDriver": "awslogs",
        "options": {
          "awslogs-group": "/ecs/logmonitor-ingestion-gateway",
          "awslogs-region": "us-east-1",
          "awslogs-stream-prefix": "ecs"
        }
      },
      "healthCheck": {
        "command": ["CMD-SHELL", "wget -qO- http://localhost:8080/actuator/health || exit 1"],
        "interval": 30,
        "timeout": 10,
        "retries": 3,
        "startPeriod": 60
      }
    }
  ]
}
```

> **Security best practice**: Store `MYSQL_PASSWORD`, `SMTP_PASSWORD`, `REDIS_PASSWORD` in **AWS Secrets Manager** and reference them via `secrets` in the task definition instead of `environment`.

#### Step 5: Store Secrets in AWS Secrets Manager

```bash
# Store SMTP password
aws secretsmanager create-secret \
  --name logmonitor/smtp-password \
  --secret-string "your-smtp-app-password"

# Store MySQL password
aws secretsmanager create-secret \
  --name logmonitor/mysql-password \
  --secret-string "your-db-password"
```

Then reference in task definition:
```json
"secrets": [
  {
    "name": "SMTP_PASSWORD",
    "valueFrom": "arn:aws:secretsmanager:us-east-1:ACCOUNT:secret:logmonitor/smtp-password"
  }
]
```

#### Step 6: Create ECS Services and ALB

```bash
# Create ECS Cluster
aws ecs create-cluster --cluster-name logmonitor

# Create each service (repeat for all 6)
aws ecs create-service \
  --cluster logmonitor \
  --service-name ingestion-gateway \
  --task-definition logmonitor-ingestion-gateway \
  --desired-count 2 \
  --launch-type FARGATE \
  --network-configuration "awsvpcConfiguration={subnets=[subnet-xxx,subnet-yyy],securityGroups=[sg-xxx],assignPublicIp=DISABLED}" \
  --load-balancers "targetGroupArn=arn:aws:elasticloadbalancing:...,containerName=ingestion-gateway,containerPort=8080"
```

### 5.3 CI/CD Automation

The included `.github/workflows/ci.yml` automatically:

1. Runs all unit tests on every push/PR
2. Builds Docker images on `main` branch merge
3. Pushes to ECR with `git SHA` tag + `latest`

**Required GitHub Secrets:**

```
AWS_ACCOUNT_ID          → Your 12-digit AWS account ID
AWS_ACCESS_KEY_ID       → IAM user with ECR push + ECS deploy permissions
AWS_SECRET_ACCESS_KEY   → Corresponding secret
```

**IAM Policy for CI User (minimum permissions):**

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": [
        "ecr:GetAuthorizationToken",
        "ecr:BatchCheckLayerAvailability",
        "ecr:InitiateLayerUpload",
        "ecr:UploadLayerPart",
        "ecr:CompleteLayerUpload",
        "ecr:PutImage"
      ],
      "Resource": "*"
    }
  ]
}
```

---

## 6. Scaling Guide

### Horizontal Scaling

All 6 services are **stateless** — they read from Kafka and write to shared MySQL/Redis. Scale any service by increasing its ECS desired task count or Kubernetes replica count.

| Service | Scale Factor | Bottleneck |
|---------|-------------|------------|
| `ingestion-gateway` | Scale with ingestion volume | Kafka producer throughput |
| `log-preprocessor` | Scale = Kafka topic partitions | MySQL write IOPS |
| `severity-classifier` | Scale with log volume | Redis INCR latency |
| `log-indexer` | Scale with log volume | Redis write throughput |
| `anomaly-detector` | **Single active instance recommended** | Model retraining is not distributed |
| `alert-manager` | 2–3 instances max | Redis SETNX dedup is atomic |

### Kafka Partitions

Kafka topic partitions determine the maximum parallelism for consumers. Pre-created partition counts:

```
raw-logs:    6 partitions  (6 concurrent preprocessor threads)
parsed-logs: 6 partitions  (6 concurrent classifier/indexer threads)
alerts:      3 partitions  (3 concurrent alert-manager threads)
```

To increase throughput: add more partitions **and** more consumer replicas (must match or be multiples of partition count).

### MySQL Connection Pool Sizing

Each service running as N replicas will open `N × maxPoolSize` connections. Default pool size is 10 per service:

```
ingestion-gateway:     0 (no DB)
log-preprocessor:      10 connections × 3 replicas = 30
severity-classifier:   0 (no DB)
log-indexer:           10 connections × 2 replicas = 20
anomaly-detector:       5 connections × 1 replica  =  5
alert-manager:          8 connections × 2 replicas = 16
Total:                                               71/max
```

For `db.r6g.large` (MySQL max_connections=640), this is well within limits.

---

## 7. Monitoring & Observability

### Prometheus Metrics

All services expose `/actuator/prometheus`. Add to your `prometheus.yml`:

```yaml
scrape_configs:
  - job_name: 'logmonitor'
    metrics_path: '/actuator/prometheus'
    static_configs:
      - targets:
          - 'logmonitor-ingestion-gateway:8080'
          - 'logmonitor-log-preprocessor:8081'
          - 'logmonitor-severity-classifier:8082'
          - 'logmonitor-log-indexer:8083'
          - 'logmonitor-anomaly-detector:8084'
          - 'logmonitor-alert-manager:8085'
```

### Key Metrics to Monitor

| Metric | Service | Alert Condition |
|--------|---------|-----------------|
| `kafka.consumer.records-lag-max` | preprocessor, classifier | > 10,000 (consumer falling behind) |
| `hikaricp.connections.active` | preprocessor | > 90% of pool max |
| `jvm.memory.used` | anomaly-detector | > 85% of heap |
| `http.server.requests` (5xx rate) | ingestion-gateway | > 1% error rate |
| Redis `connected_clients` | indexer, classifier | > 80% of `maxclients` |

### Structured Logging

All services use JSON-structured log output. Example Logback pattern for ECS log ingestion:

```yaml
# application.yml — add to each service for JSON logging
logging:
  pattern:
    console: '{"timestamp":"%d{ISO8601}","level":"%level","service":"${spring.application.name}","thread":"%thread","logger":"%logger{36}","message":"%msg"}%n'
```

### CloudWatch Dashboard (AWS)

```bash
# Create a CloudWatch log group for each service
for svc in ingestion-gateway log-preprocessor severity-classifier log-indexer anomaly-detector alert-manager; do
  aws logs create-log-group --log-group-name /ecs/logmonitor-$svc
  aws logs put-retention-policy \
    --log-group-name /ecs/logmonitor-$svc \
    --retention-in-days 14
done
```

---

## 8. Troubleshooting

### Service fails to start — "Could not connect to Kafka"

**Cause**: Kafka is not yet ready.

```bash
# Check Kafka health
docker-compose logs kafka | tail -20

# Manually verify Kafka is accepting connections
docker exec logmonitor-kafka \
  kafka-topics --bootstrap-server localhost:29092 --list
```

**Fix**: Services will auto-retry. If consistently failing, verify `KAFKA_BOOTSTRAP_SERVERS` points to the correct internal address (`kafka:29092` in Docker, not `localhost:9092`).

---

### Service fails to start — "Access denied for user 'loguser'"

**Cause**: MySQL not fully initialized or credentials mismatch.

```bash
# Check MySQL initialization logs
docker-compose logs mysql | grep -i "error\|warn\|ready"

# Test connection manually
docker exec -it logmonitor-mysql \
  mysql -u loguser -plogpassword logmonitor -e "SELECT 1;"
```

**Fix**: Run `docker-compose down -v && docker-compose up -d`. The `-v` flag removes the MySQL data volume so initialization reruns.

---

### Alerts not being sent via email

1. Check `ALERT_EMAIL_ENABLED=true` is set
2. Verify SMTP credentials:
   ```bash
   curl https://smtp.gmail.com -v 2>&1 | head -20
   ```
3. Check alert-manager logs:
   ```bash
   docker-compose logs alert-manager | grep -i "email\|mail\|smtp"
   ```
4. Gmail: ensure an **App Password** is used, not the account password.

---

### Anomaly Detector model never trains

**Cause**: Insufficient log data in MySQL (minimum 10 rows with `feature_vector` set).

```bash
# Check feature vector count in MySQL
docker exec logmonitor-mysql \
  mysql -u loguser -plogpassword logmonitor \
  -e "SELECT COUNT(*) FROM log_entries WHERE feature_vector IS NOT NULL;"

# Trigger manual retrain after ingesting 10+ logs
curl -X POST http://localhost:8084/api/v1/anomaly/retrain
```

---

### Redis connection refused

```bash
# Verify Redis is running
docker-compose logs redis

# Test connection
docker exec logmonitor-redis redis-cli ping
# Expected: PONG

# Check current Redis key count
docker exec logmonitor-redis redis-cli DBSIZE
```

---

### High Kafka consumer lag

```bash
# Check consumer group offsets
docker exec logmonitor-kafka \
  kafka-consumer-groups \
    --bootstrap-server localhost:29092 \
    --describe \
    --group log-preprocessor

# Expected: LAG column shows near-0 for healthy systems
```

**Fix**: Scale up the lagging consumer service. Ensure the number of replicas ≤ number of Kafka partitions.

---

### Verify end-to-end flow

Use this sequence to confirm the full pipeline is working:

```bash
# 1. Ingest
LOG_ID=$(curl -s -X POST http://localhost:8080/api/v1/logs/ingest \
  -H "Content-Type: application/json" \
  -d '{"serviceId":"svc-debug","message":"[FATAL] 2024-01-15 10:00:00 System crash","timestamp":"2024-01-15T10:00:00"}' \
  | python -c "import sys,json; print(json.load(sys.stdin)['logId'])")
echo "Log ID: $LOG_ID"

# 2. Wait for async processing
sleep 5

# 3. Check Redis index
curl "http://localhost:8083/api/v1/logs/recent?service=svc-debug"

# 4. Check alert was generated
curl "http://localhost:8085/api/v1/alerts?service=svc-debug" | python -m json.tool

# 5. Acknowledge all alerts for cleanup
ALERT_ID=$(curl -s "http://localhost:8085/api/v1/alerts?service=svc-debug" \
  | python -c "import sys,json; alerts=json.load(sys.stdin)['content']; print(alerts[0]['id'] if alerts else '')")
[ -n "$ALERT_ID" ] && curl -s -X POST "http://localhost:8085/api/v1/alerts/$ALERT_ID/acknowledge"
```
