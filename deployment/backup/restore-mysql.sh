#!/usr/bin/env bash
set -euo pipefail

if [[ $# -lt 1 ]]; then
  echo "Usage: $0 <path-to-backup.sql.gz> [target_db_name]"
  exit 1
fi

BACKUP_FILE="$1"
TARGET_DB="${2:-quan_ly_thuctap}"

if [[ ! -f "${BACKUP_FILE}" ]]; then
  echo "Backup file not found: ${BACKUP_FILE}"
  exit 1
fi

gzip -t "${BACKUP_FILE}"
gunzip -c "${BACKUP_FILE}" | mysql "${TARGET_DB}"
echo "Restore completed into database: ${TARGET_DB}"
