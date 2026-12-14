#!/usr/bin/env bash
set -euo pipefail

BACKUP_DIR="${BACKUP_DIR:-./backups}"
TIMESTAMP="$(date -u +%Y%m%dT%H%M%SZ)"
COMPOSE_FILE="${COMPOSE_FILE:-docker-compose.yml}"

mkdir -p "$BACKUP_DIR"

echo "[backup] Dumping PostgreSQL database..."
docker-compose -f "$COMPOSE_FILE" exec -T postgres \
  pg_dump -U "${POSTGRES_USER:-hrms_app}" -d "${POSTGRES_DB:-hrms}" -Fc \
  > "${BACKUP_DIR}/hrms_${TIMESTAMP}.dump"

sha256sum "${BACKUP_DIR}/hrms_${TIMESTAMP}.dump" > "${BACKUP_DIR}/hrms_${TIMESTAMP}.dump.sha256"
echo "[backup] Created ${BACKUP_DIR}/hrms_${TIMESTAMP}.dump"

