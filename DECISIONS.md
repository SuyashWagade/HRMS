# Architectural & Design Decisions (`DECISIONS.md`)

## ADR-001: Modular Monolith in a Single Monorepo
- **Decision:** Build the backend as a Spring Boot (Kotlin) modular monolith in a single monorepo (`/backend`, `/web`, `/mobile`, `/infra`, `/docs`), with async side effects handled via a PostgreSQL transactional outbox (`outbox_events`).
- **Reason:** Avoids distributed-systems overhead, network hops, and split-transaction bugs for a single-company HRMS, while keeping clean module boundaries (`identity`, `organization`, `employee`, `attendance`, `leave`, `approval`, `payroll`, `notification`, `reporting`, `audit`).

## ADR-002: Single Source of Truth for Approvals
- **Decision:** Omit a separate `leave_approvals` table and route all approvals (leave, regularisation, outside movement, overtime, shift change, document request) through `approval_workflows`, `approval_steps`, `approval_instances`, and `approval_actions`.
- **Reason:** Section 7 explicitly permits merging tables to avoid two sources of truth. One engine guarantees consistent delegation, snapshots, self-approval prevention, and audit trails.

## ADR-003: Pinned Tech Stack Versions
- **Decision:**
  - **Backend:** Kotlin `2.0.21`, Spring Boot `3.4.2`, Java `17` (LTS), Gradle `8.12`, PostgreSQL `16-alpine`, Redis `7-alpine`, Flyway, SpringDoc OpenAPI `2.8.x`.
  - **Web Admin:** React `18.3.1`, TypeScript `5.6.x`, Vite `6.x`, TanStack Query `5.x`, React Hook Form + Zod.
  - **Mobile:** React Native `0.76.x` (bare workflow, TypeScript) with Kotlin Android native modules for biometric prompt, camera, location, and notifications.
  - **Object Storage (Dev/Self-hosted):** MinIO (S3-compatible API) in Docker Compose.
- **Reason:** All versions are stable, LTS/production-proven, and compatible with Java 17 and Node 22 present in the workspace. (Note: `VERIFY` exact patch availability against Maven Central / npm when building in Phase 2.)

## ADR-004: Separation of Duties on Sensitive Data
- **Decision:** `SUPER_ADMIN` can manage system settings, roles, permissions, and view audit logs, but does not receive raw payroll/salary/bank view permissions by default unless explicitly assigned. `PAYROLL_ADMIN` and authorized `HR_ADMIN` hold payroll/bank scopes.
- **Reason:** Enforces least privilege and financial separation of duties required by Section 3 & Section 8.

## ADR-005: Paid Lunch Excess Handling
- **Decision:** Under the 9-hour flexible policy (including up to 60 min paid lunch), lunch breaks `<= 60 min` add `0` deductible minutes. Only lunch duration exceeding `60 min` (`lunch_minutes - 60`) is added to deductible break minutes when computing Expected Exit.
- **Reason:** Aligns Section 4.1 ("paid lunch of up to 60 minutes") with Section 4.2 gap classification and Section 10's example (`09:15` + `30m` personal outing → `18:45`).

## ADR-006: Append-Only Ledger & Outbox Patterns
- **Decision:** `attendance_punches`, `leave_transactions`, `audit_logs` (with hash chaining), and `outbox_events` are append-only. No `UPDATE` or `DELETE` is permitted on raw punches or leave ledger entries.
- **Reason:** Guarantees financial/attendance auditability, idempotent retries (`client_event_id`), and reliable async notifications without distributed transactions.

## ADR-007: Timestamps in UTC, Business Dates in Company/Branch Timezone
- **Decision:** Store all instants as `timestamptz` (UTC) and all attendance/leave calendar dates as `date` evaluated in the employee's branch (or company `Asia/Kolkata`) timezone.
- **Reason:** Prevents DST/timezone drift and cleanly supports night shifts where `business_date` is the shift start date.

## ADR-008: Environment-Driven Admin Bootstrap & Hash-Chained Audit Logs
- **Decision:** Bootstrap the initial `SUPER_ADMIN` account only when `users` is empty and `HRMS_BOOTSTRAP_ADMIN_EMAIL`/`HRMS_BOOTSTRAP_ADMIN_PASSWORD` are provided; chain `audit_logs` rows using SHA-256 (`prev_hash` -> `event_hash`) and redact sensitive keys (`password`, `pan`, `bankaccountnumber`, `salary`, etc.).
- **Reason:** Avoids hardcoded credentials in migrations/code while providing tamper-evident audit trails without leaking PII/salary data.


