# ==============================================
# Multi-stage Dockerfile for Log Preprocessor
# ==============================================
FROM maven:3.9-eclipse-temurin-17-alpine AS builder
WORKDIR /build
COPY pom.xml .
COPY common/pom.xml common/pom.xml
COPY common/src common/src
COPY log-preprocessor/pom.xml log-preprocessor/pom.xml
COPY log-preprocessor/src log-preprocessor/src
RUN mvn -pl common,log-preprocessor -am clean package -DskipTests -B -q

FROM eclipse-temurin:17-jre-alpine AS runtime
WORKDIR /app
RUN addgroup -S appgroup && adduser -S appuser -G appgroup
USER appuser
COPY --from=builder /build/log-preprocessor/target/*.jar app.jar
EXPOSE 8081
ENTRYPOINT ["java","-XX:+UseContainerSupport","-XX:MaxRAMPercentage=75.0","-XX:+UseG1GC","-Djava.security.egd=file:/dev/./urandom","-jar","app.jar"]
