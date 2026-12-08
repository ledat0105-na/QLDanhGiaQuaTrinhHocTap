#!/usr/bin/env bash
set -euo pipefail

BACKUP_DIR="${BACKUP_DIR:-/var/backups/thuctap}"
DB_NAME="${DB_NAME:-quan_ly_thuc_tap}"
RETENTION_DAYS="${RETENTION_DAYS:-14}"
TIMESTAMP="$(date +%Y%m%d_%H%M%S)"
OUT_FILE="${BACKUP_DIR}/${DB_NAME}_${TIMESTAMP}.sql.gz"

mkdir -p "${BACKUP_DIR}"
mysqldump --single-transaction --routines --triggers --events "${DB_NAME}" | gzip > "${OUT_FILE}"
chmod 600 "${OUT_FILE}"

# Verify gzip integrity
gzip -t "${OUT_FILE}"

# Prune old backups
find "${BACKUP_DIR}" -name "${DB_NAME}_*.sql.gz" -mtime +"${RETENTION_DAYS}" -delete
echo "Backup completed and verified: ${OUT_FILE}"
