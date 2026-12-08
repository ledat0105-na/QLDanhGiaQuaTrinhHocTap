#!/usr/bin/env bash
# Sao lưu tự động MySQL 8 từ Docker Compose (--single-transaction, xoay vòng retention, ghi log JSON).
# KHÔNG in mật khẩu ra stdout/log. Đọc MYSQL_ROOT_PASSWORD và MYSQL_DATABASE từ môi trường.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
BACKUP_DIR="${BACKUP_DIR:-$REPO_ROOT/backups}"
RETENTION_DAYS="${RETENTION_DAYS:-14}"
MYSQL_DATABASE="${MYSQL_DATABASE:-quan_ly_thuc_tap}"
SERVICE_NAME="${SERVICE_NAME:-mysql}"

mkdir -p "$BACKUP_DIR"
LOG_FILE="$BACKUP_DIR/backup-history.jsonl"
TS="$(date -u +%Y%m%d_%H%M%S)"
OUT_FILE="$BACKUP_DIR/${MYSQL_DATABASE}_${TS}.sql.gz"

log_json() {
  printf '{"ts":"%s","status":"%s","detail":"%s"}\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$1" "$2" >> "$LOG_FILE"
}

if [[ -z "${MYSQL_ROOT_PASSWORD:-}" ]]; then
  log_json "FAILED" "Missing MYSQL_ROOT_PASSWORD"
  echo "ERROR: Missing MYSQL_ROOT_PASSWORD" >&2
  exit 1
fi

if docker compose -f "$REPO_ROOT/docker-compose.yml" exec -T -e MYSQL_PWD="$MYSQL_ROOT_PASSWORD" "$SERVICE_NAME" \
    mysqldump -u root --single-transaction --routines --triggers --hex-blob "$MYSQL_DATABASE" \
    | gzip -9 > "$OUT_FILE"; then
  BYTES="$(wc -c < "$OUT_FILE")"
  if [[ "$BYTES" -lt 256 ]]; then
    rm -f "$OUT_FILE"
    log_json "FAILED" "Dump too small (${BYTES} bytes)"
    exit 1
  fi
  find "$BACKUP_DIR" -type f -name "${MYSQL_DATABASE}_*.sql.gz" -mtime +"$RETENTION_DAYS" -delete
  log_json "OK" "$(basename "$OUT_FILE") (${BYTES} bytes)"
  echo "Backup OK: $OUT_FILE ($BYTES bytes)"
else
  rm -f "$OUT_FILE"
  log_json "FAILED" "mysqldump exited non-zero"
  exit 1
fi
