# Multi-stage Dockerfile for Unified TLS Socket Server (UnifiedServerMain, port 9443 only)
# Web/REST (port 8080) is intentionally NOT started or exposed in this container.

FROM eclipse-temurin:17-jdk-jammy AS builder
WORKDIR /workspace
COPY gradlew gradlew.bat settings.gradle build.gradle ./
COPY gradle ./gradle
COPY common ./common
COPY server ./server
RUN mkdir -p client \
    && sed -i 's/\r$//' ./gradlew \
    && chmod +x ./gradlew \
    && ./gradlew :server:jar :server:copyRuntimeLibs -x test --no-daemon --console=plain

FROM eclipse-temurin:17-jre-jammy AS runtime
RUN groupadd --system --gid 1001 appgroup \
    && useradd --system --uid 1001 --gid appgroup --home-dir /app --shell /usr/sbin/nologin appuser

WORKDIR /app
COPY --from=builder /workspace/server/build/libs/*-plain.jar /app/server.jar
COPY --from=builder /workspace/server/build/runtime-libs/ /app/libs/

RUN mkdir -p /app/logs /app/certs && chown -R appuser:appgroup /app

USER appuser

ENV SERVER_HOST=0.0.0.0 \
    SERVER_PORT=9443 \
    SERVER_HEADLESS=true \
    APP_ENV=PRODUCTION \
    INTERNSHIP_MODE=mysql \
    TLS_ENABLED=true \
    JAVA_TOOL_OPTIONS="-Xms256m -Xmx512m" \
    MONITORING_LOG=/app/logs/monitoring-events.log

EXPOSE 9443

HEALTHCHECK --interval=30s --timeout=5s --start-period=25s --retries=3 \
    CMD java -cp "/app/server.jar:/app/libs/*" vn.quanlythuctap.server.socket.SocketHealthCheck 127.0.0.1 "${SERVER_PORT}"

ENTRYPOINT ["java", "-cp", "/app/server.jar:/app/libs/*", "vn.quanlythuctap.server.UnifiedServerMain"]
