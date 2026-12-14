#!/usr/bin/env sh
# Công cụ phục hồi khẩn cấp tài khoản QUAN_TRI chạy trực tiếp trên máy chủ / container (không qua mạng).
# Cách dùng trong Docker Compose:
#   docker compose exec app sh -c 'java -cp "/app/server.jar:/app/libs/*" vn.quanlythuctap.server.AdminRecoveryMain \
#     --username=admin_prod --reason="Mo khoa quan tri ket ep doi mat khau" --audit-log=/app/logs/admin-recovery.log'
# Hoặc trên máy chủ Linux đã build:
#   DB_URL="..." DB_USER="..." DB_PASSWORD="..." ./scripts/admin-recovery.sh --username=admin_prod --reason="..."

set -eu

if [ -f "/app/server.jar" ] && [ -d "/app/libs" ]; then
    CP="/app/server.jar:/app/libs/*"
else
    SCRIPT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
    REPO_ROOT=$(CDPATH= cd -- "$SCRIPT_DIR/.." && pwd)
    CP="$REPO_ROOT/server/build/classes/java/main:$REPO_ROOT/common/build/classes/java/main:$REPO_ROOT/server/build/runtime-libs/*"
fi

exec java -cp "$CP" vn.quanlythuctap.server.AdminRecoveryMain "$@"
