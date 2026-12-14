# Multi-stage Dockerfile for Unified TLS Socket Server (UnifiedServerMain, port 9443 only)
# Web/REST (port 8080) is intentionally NOT started or exposed in this container.
# Local AdminRecoveryMain CLI & script are EXCLUDED by default in production images
# unless explicitly built with --build-arg INCLUDE_ADMIN_RECOVERY=true.

FROM eclipse-temurin:17-jdk-jammy AS builder
ARG INCLUDE_ADMIN_RECOVERY=false
WORKDIR /workspace
COPY gradlew gradlew.bat settings.gradle build.gradle ./
COPY gradle ./gradle
COPY common ./common
COPY server ./server
COPY scripts/admin-recovery.sh /tmp/admin-recovery.sh
RUN mkdir -p client /workspace/recovery-stage \
    && sed -i 's/\r$//' ./gradlew \
    && chmod +x ./gradlew \
    && ./gradlew :server:jar :server:copyRuntimeLibs -PincludeAdminRecovery=${INCLUDE_ADMIN_RECOVERY} -x test --no-daemon --console=plain \
    && if [ "${INCLUDE_ADMIN_RECOVERY}" = "true" ]; then \
         sed 's/\r$//' /tmp/admin-recovery.sh > /workspace/recovery-stage/admin-recovery.sh \
         && chmod 700 /workspace/recovery-stage/admin-recovery.sh; \
       fi \
    && rm -f /tmp/admin-recovery.sh

FROM eclipse-temurin:17-jre-jammy AS runtime
RUN groupadd --system --gid 1001 appgroup \
    && useradd --system --uid 1001 --gid appgroup --home-dir /app --shell /usr/sbin/nologin appuser

WORKDIR /app
COPY --from=builder /workspace/server/build/libs/*-plain.jar /app/server.jar
COPY --from=builder /workspace/server/build/runtime-libs/ /app/libs/
COPY --from=builder /workspace/recovery-stage/ /app/recovery/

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
