#!/usr/bin/env bash
set -euo pipefail

DUMP_FILE="${1:?Usage: restore_drill.sh <path-to-dump-file>}"
COMPOSE_FILE="${COMPOSE_FILE:-docker-compose.yml}"
DRILL_DB="hrms_restore_drill"

echo "[restore-drill] Verifying checksum if present..."
if [ -f "${DUMP_FILE}.sha256" ]; then
  sha256sum -c "${DUMP_FILE}.sha256"
fi

echo "[restore-drill] Creating temporary drill database ${DRILL_DB}..."
docker-compose -f "$COMPOSE_FILE" exec -T postgres \
  psql -U "${POSTGRES_USER:-hrms_app}" -d postgres -c "DROP DATABASE IF EXISTS ${DRILL_DB}; CREATE DATABASE ${DRILL_DB};"

echo "[restore-drill] Restoring dump into ${DRILL_DB}..."
docker-compose -f "$COMPOSE_FILE" exec -T postgres \
  pg_restore -U "${POSTGRES_USER:-hrms_app}" -d "${DRILL_DB}" --no-owner < "$DUMP_FILE"

echo "[restore-drill] Verifying core table row counts..."
docker-compose -f "$COMPOSE_FILE" exec -T postgres \
  psql -U "${POSTGRES_USER:-hrms_app}" -d "${DRILL_DB}" -c "SELECT count(*) AS roles FROM roles; SELECT count(*) AS employees FROM employees;"

echo "[restore-drill] Cleaning up temporary drill database..."
docker-compose -f "$COMPOSE_FILE" exec -T postgres \
  psql -U "${POSTGRES_USER:-hrms_app}" -d postgres -c "DROP DATABASE ${DRILL_DB};"

echo "[restore-drill] Restore drill PASSED."

