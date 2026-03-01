# =============================================
# Multi-stage Dockerfile for Ingestion Gateway
# =============================================
FROM maven:3.9-eclipse-temurin-17-alpine AS builder
WORKDIR /build

# Copy parent POM and common module first (for layer caching)
COPY pom.xml .
COPY common/pom.xml common/pom.xml
COPY common/src common/src
COPY ingestion-gateway/pom.xml ingestion-gateway/pom.xml
COPY ingestion-gateway/src ingestion-gateway/src

# Build only ingestion-gateway and its dependencies
RUN mvn -pl common,ingestion-gateway -am clean package -DskipTests -B -q

# =============================================
# Runtime image — minimal JRE alpine
# =============================================
FROM eclipse-temurin:17-jre-alpine AS runtime
WORKDIR /app

# Non-root user for security
RUN addgroup -S appgroup && adduser -S appuser -G appgroup
USER appuser

COPY --from=builder /build/ingestion-gateway/target/*.jar app.jar

EXPOSE 8080

ENTRYPOINT ["java", \
  "-XX:+UseContainerSupport", \
  "-XX:MaxRAMPercentage=75.0", \
  "-XX:+UseG1GC", \
  "-Djava.security.egd=file:/dev/./urandom", \
  "-jar", "app.jar"]
