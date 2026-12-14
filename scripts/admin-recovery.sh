#!/usr/bin/env sh
# CÔNG CỤ PHỤC HỒI QUẢN TRỊ CỤC BỘ — CHỈ CHẠY TRỰC TIẾP TRÊN MÁY CHỦ CÓ QUYỀN CSDL (KHÔNG QUA MẠNG).
# - Thông tin kết nối DB CHỈ đọc từ biến môi trường DB_URL, DB_USER, DB_PASSWORD (từ chối tham số dòng lệnh).
# - KHÔNG in mật khẩu ra stdout/stderr/lịch sử shell, KHÔNG ghi mật khẩu tạm vào log.
# - Image Docker production mặc định KHÔNG chứa script/lớp này trừ khi build với --build-arg INCLUDE_ADMIN_RECOVERY=true.
#
# Cách dùng (sau khi đã nạp DB_URL, DB_USER, DB_PASSWORD từ môi trường máy chủ):
#   ./scripts/admin-recovery.sh --username=admin_prod --reason="Mo khoa quan tri ket ep doi mat khau"
#   ./scripts/admin-recovery.sh --username=admin_prod --reason="Cap mat khau khan cap" --reset-password=true --password-out=/tmp/admin-once.pwd

set -eu

if [ -z "${DB_URL:-}" ] || [ -z "${DB_USER:-}" ]; then
    echo "[ADMIN-RECOVERY ERROR] Thieu bien moi truong DB_URL hoac DB_USER (khong nhan thong tin DB qua tham so dong lenh)." >&2
    exit 1
fi

for arg in "$@"; do
    case "$arg" in
        --db-*|--jdbc-*|--password=*|-p*|--secret=*)
            echo "[ADMIN-RECOVERY ERROR] Khong cho phep truyen thong tin/mat khau CSDL qua tham so dong lenh." >&2
            exit 1
            ;;
    esac
done

if [ -f "/app/server.jar" ] && [ -d "/app/libs" ]; then
    CP="/app/server.jar:/app/libs/*"
else
    SCRIPT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
    REPO_ROOT=$(CDPATH= cd -- "$SCRIPT_DIR/.." && pwd)
    CP="$REPO_ROOT/server/build/classes/java/main:$REPO_ROOT/common/build/classes/java/main:$REPO_ROOT/server/build/runtime-libs/*"
fi

exec java -cp "$CP" vn.quanlythuctap.server.AdminRecoveryMain "$@"
