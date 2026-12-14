# Deployment, Operations & UAT Guide

## 1. Development Quickstart
```bash
cp .env.example .env
# Edit .env and replace all CHANGE_ME_* values
docker-compose up --build -d
```
- Web Admin: `http://localhost:8080`
- OpenAPI / Swagger UI (dev only): `http://localhost:8080/api/v1/swagger-ui.html`

## 2. Production Deployment (`docker-compose.prod.yml`)
1. **Secrets:** Generate cryptographically random 32+ byte keys for `JWT_SECRET`, `FIELD_ENCRYPTION_KEY`, `POSTGRES_PASSWORD`, `REDIS_PASSWORD`, and `S3_SECRET_KEY`. Never commit `.env`.
2. **TLS Certificates:** Place `fullchain.pem` and `privkey.pem` in `infra/certs/`.
3. **Network Security:** `docker-compose.prod.yml` exposes **only** Nginx (`80`/`443`). PostgreSQL and Redis have zero public ports.
4. **Start:**
   ```bash
   docker-compose -f docker-compose.prod.yml up --build -d
   ```
   Flyway (`V1`–`V7`) runs automatically on backend startup.

## 3. Backup & Tested Restore Drill
```bash
chmod +x infra/scripts/backup.sh infra/scripts/restore_drill.sh
./infra/scripts/backup.sh
./infra/scripts/restore_drill.sh ./backups/hrms_<TIMESTAMP>.dump
```

## 4. Pre-Go-Live Verification Checklist (`VERIFY`)
- [ ] **VERIFY:** PF, ESI, Maharashtra Professional Tax (`PT_MH`), and TDS slabs in `statutory_rules` reviewed by CA/Payroll Counsel.
- [ ] **VERIFY:** Shift daily/weekly hour limits reviewed under India Labour Codes & Maharashtra Shops & Establishments Act.
- [ ] **VERIFY:** DPDP Act 2023 / Rules 2025 privacy notice, retention schedule, and breach response runbook approved.
- [ ] **VERIFY:** `gradle test` (all unit & Testcontainers integration tests) and restore drill executed on target host.

