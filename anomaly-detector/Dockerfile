# =============================================
# Multi-stage Dockerfile for Anomaly Detector
# =============================================
FROM maven:3.9-eclipse-temurin-17-alpine AS builder
WORKDIR /build
COPY pom.xml .
COPY common/pom.xml common/pom.xml
COPY common/src common/src
COPY anomaly-detector/pom.xml anomaly-detector/pom.xml
COPY anomaly-detector/src anomaly-detector/src
RUN mvn -pl common,anomaly-detector -am clean package -DskipTests -B -q

FROM eclipse-temurin:17-jre-alpine AS runtime
WORKDIR /app
RUN addgroup -S appgroup && adduser -S appuser -G appgroup

# Writable directory for model persistence
RUN mkdir -p /tmp/models && chown appuser /tmp/models
USER appuser

COPY --from=builder /build/anomaly-detector/target/*.jar app.jar
EXPOSE 8084
ENTRYPOINT ["java","-XX:+UseContainerSupport","-XX:MaxRAMPercentage=75.0",\
    "-XX:+UseG1GC","-Djava.security.egd=file:/dev/./urandom",\
    "-DMODEL_SAVE_PATH=/tmp/models/isolation-forest.model",\
    "-jar","app.jar"]
