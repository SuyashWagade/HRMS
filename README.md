# Enterprise HRMS

A production-oriented, single-company **Human Resource Management System (HRMS)** built as a **Kotlin + Spring Boot modular monolith**, **React + TypeScript Web Admin**, and **React Native + TypeScript (Android Kotlin) Mobile App**, backed by **PostgreSQL 16**, **Redis 7**, and **S3-compatible storage (MinIO)**.

> **Compliance Notice (`VERIFY`):** India Labour Codes, Maharashtra Shops & Establishments hour limits, PF/ESI/Maharashtra Professional Tax slabs, TDS, and DPDP Act 2023 / Rules 2025 workflows are configurable and effective-dated in the database, and must be verified with a qualified legal/CA professional before production go-live.

---

## Key Features

- **Identity, RBAC & Security:**
  - 7 roles (`SUPER_ADMIN`, `HR_ADMIN`, `HR_EXECUTIVE`, `DEPT_MANAGER`, `TEAM_LEADER`, `EMPLOYEE`, `PAYROLL_ADMIN`) with backend-enforced data scopes (`SELF`, `TEAM`, `DEPT`, `BRANCH`, `COMPANY`).
  - Short-lived JWT access tokens + SHA-256 hashed rotating refresh tokens with **family reuse detection** and brute-force lockout.
  - AES-256-GCM encryption for bank account, PAN, UAN, and ESIC numbers + last-4 masking.
  - Tamper-resistant SHA-256 hash-chained `audit_logs` with sensitive-key redaction.
- **Employee Lifecycle & Organization:**
  - Branches, departments, designations, auto-generated employee codes (`EMP-XXXX`), employment history, and status transitions (`PROBATION`, `CONFIRMED`, `NOTICE_PERIOD`, `RESIGNED`, `TERMINATED`, `INACTIVE`).
- **Reusable Approval Engine & In-App Notifications:**
  - Single workflow engine for Leave, Regularisation, Outside Movements, Overtime, Shift Change, and Document Requests.
  - Workflow snapshots at submission time, strict self-approval block (`403`), delegation, mandatory rejection comments, and PostgreSQL transactional outbox notifications.
- **Flexible Attendance & Shifts:**
  - `09:00–10:30` flexible check-in window, 9h required net time including up to 60m paid lunch, `Expected Exit = Counted Start + Required Net + Deductible Breaks`.
  - Append-only raw punches with `clientEventId` idempotency, offline punch review, gap classification (`LUNCH`, `PERSONAL`, `OFFICIAL_WORK`, `CLIENT_VISIT`, `BANK_WORK`, `MEDICAL`), regularisation, and night shifts.
- **Leave Management (April–March Leave Year):**
  - Append-only `leave_transactions` ledger as source of truth, rebuildable `employee_leave_balances`, pessimistic row locking (`SELECT ... FOR UPDATE`), overlap & double-deduction prevention, half-day, and sandwich rule (default OFF).
- **Payroll & Reporting:**
  - Effective-dated `statutory_rules` (PF, ESI, Maharashtra PT, TDS), `BigDecimal`/`NUMERIC` calculations, `DRAFT → REVIEW → APPROVED → LOCKED` workflow, automatic payslip publishing, and CSV export with formula-injection protection.

---

## Architecture & Tech Stack

| Layer | Technology |
|---|---|
| **Backend** | Kotlin 2.0.21, Spring Boot 3.4.2, Spring Security, JPA/Hibernate, Flyway (`V1`–`V7`), OpenAPI |
| **Database & Cache** | PostgreSQL 16, Redis 7, MinIO (S3-compatible) |
| **Web Admin** | React 18, TypeScript, Vite 6, TanStack Query, React Hook Form, Zod |
| **Mobile** | React Native 0.76, TypeScript, React Navigation, Zustand, Keychain Secure Storage |
| **Ops & CI** | Docker, Docker Compose, Nginx (TLS + rate limiting), GitHub Actions |

Detailed architecture diagrams (Mermaid ER diagram, modular monolith, attendance state flowchart, and role matrix) are in [docs/phase-1-architecture.md](docs/phase-1-architecture.md).

---

## Quickstart (Docker Compose)

```bash
cp .env.example .env
# Edit .env and replace all CHANGE_ME_* values
docker-compose up --build -d
```

- **Web Admin:** `http://localhost:8080`
- **API OpenAPI / Swagger UI (dev only):** `http://localhost:8080/api/v1/swagger-ui.html`
- **MinIO Console:** `http://localhost:9001`

---

## Mobile App (Android Release APK)

### Download Pre-built APK
Download the latest `app-release.apk` from the **GitHub Releases** page of this repository (built automatically on release tags `v*` via GitHub Actions).

### Build & Install via ADB Locally
```bash
cd mobile
npm install
npm run android:release   # outputs android/app/build/outputs/apk/release/app-release.apk
adb devices
adb install -r android/app/build/outputs/apk/release/app-release.apk
```

---

## Running Tests

```bash
# Backend unit + Testcontainers PostgreSQL integration tests (requires Docker)
cd backend && gradle test

# Web typecheck & production build
cd web && npm install && npm run typecheck && npm run build

# Mobile typecheck
cd mobile && npm install && npm run typecheck
```

---

## Production Deployment & Backup/Restore

See [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md) for `docker-compose.prod.yml`, TLS setup, `infra/scripts/backup.sh`, and `infra/scripts/restore_drill.sh`.

