# ==============================================
# Multi-stage Dockerfile for Severity Classifier
# ==============================================
FROM maven:3.9-eclipse-temurin-17-alpine AS builder
WORKDIR /build
COPY pom.xml .
COPY common/pom.xml common/pom.xml
COPY common/src common/src
COPY severity-classifier/pom.xml severity-classifier/pom.xml
COPY severity-classifier/src severity-classifier/src
RUN mvn -pl common,severity-classifier -am clean package -DskipTests -B -q

FROM eclipse-temurin:17-jre-alpine AS runtime
WORKDIR /app
RUN addgroup -S appgroup && adduser -S appuser -G appgroup
USER appuser
COPY --from=builder /build/severity-classifier/target/*.jar app.jar
EXPOSE 8082
ENTRYPOINT ["java","-XX:+UseContainerSupport","-XX:MaxRAMPercentage=75.0","-XX:+UseG1GC","-Djava.security.egd=file:/dev/./urandom","-jar","app.jar"]
