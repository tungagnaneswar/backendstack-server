# Stage 1: Build Spring Boot executable JAR
FROM maven:3.9-eclipse-temurin-21-alpine AS builder
WORKDIR /build

# Download dependencies first to leverage Docker layer caching
COPY pom.xml ./
RUN mvn dependency:go-offline -B

COPY lombok.config ./
COPY src ./src
RUN mvn clean package -DskipTests -B

# Stage 2: Minimal hardened non-root Java 21 runtime
FROM eclipse-temurin:21-jre-alpine AS runtime
WORKDIR /app

RUN addgroup -S appgroup && adduser -S appuser -G appgroup

COPY --from=builder --chown=appuser:appgroup /build/target/backendstack-server-1.0.0.jar /app/app.jar

USER appuser

ENV PORT=5000 \
    SERVER_ADDRESS=0.0.0.0 \
    JAVA_OPTS="-XX:MaxRAMPercentage=75.0 -XX:InitialRAMPercentage=25.0 -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/./urandom"

EXPOSE 5000

HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
  CMD wget -qO- "http://127.0.0.1:${PORT}/" || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
