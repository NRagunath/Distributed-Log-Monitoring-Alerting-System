# =============================================
# Multi-stage Dockerfile for Alert Manager
# =============================================
FROM maven:3.9-eclipse-temurin-17-alpine AS builder
WORKDIR /build
COPY pom.xml .
COPY common/pom.xml common/pom.xml
COPY common/src common/src
COPY alert-manager/pom.xml alert-manager/pom.xml
COPY alert-manager/src alert-manager/src
RUN mvn -pl common,alert-manager -am clean package -DskipTests -B -q

FROM eclipse-temurin:17-jre-alpine AS runtime
WORKDIR /app
RUN addgroup -S appgroup && adduser -S appuser -G appgroup
USER appuser
COPY --from=builder /build/alert-manager/target/*.jar app.jar
EXPOSE 8085
ENTRYPOINT ["java","-XX:+UseContainerSupport","-XX:MaxRAMPercentage=75.0","-XX:+UseG1GC","-Djava.security.egd=file:/dev/./urandom","-jar","app.jar"]
