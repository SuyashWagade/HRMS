# Phase 1: Architecture, Role Matrix, ER Diagram & API Conventions

---

## 1. Assumptions & Spec Conflicts

### Assumptions
1. **Employee Count (`[ENTER]`):** Designed for 50–1,000 employees on a single-node/small-cluster deployment, with indexes, pagination, and Redis caching supporting 10,000+ employees without architectural changes.
2. **Object Storage in Dev:** MinIO (S3-compatible) runs in Docker Compose for private employee documents and payslips with pre-signed expiring URLs.
3. **Mobile Native Modules:** React Native bare workflow (`0.76.x`, TypeScript) is chosen over managed Expo Go so Kotlin Android modules (BiometricPrompt, CameraX, FusedLocationProvider, FCM) can be written cleanly without ejection friction.
4. **India Statutory & DPDP Compliance (`VERIFY`):** All PF, ESI, Maharashtra PT, TDS slabs, and Labour Code hour limits are stored as effective-dated database records (`statutory_rules` / `system_settings`) and marked **VERIFY** for legal/CA review before production go-live.

### Spec Conflicts & Proposed Resolutions
| # | Conflict / Ambiguity | Proposed Default |
|---|---|---|
| 1 | Section 7 lists both `leave_approvals` and `approval_workflows`/`approval_instances`/`approval_actions`. | Drop `leave_approvals` (allowed by Section 7) and use the single unified approval engine for all request types. |
| 2 | Paid lunch up to 60 min (4.1) vs gap classification (4.2). | Lunch gap `<= 60 min` adds `0` deductible minutes; excess (`lunch - 60`) is deductible and extends Expected Exit. |
| 3 | Actual IN/OUT intervals vs First-IN/Last-OUT (4.2). | Default policy uses Actual IN/OUT intervals. First-IN/Last-OUT is selectable per `attendance_policies` row and deducts logged personal/unapproved breaks. |
| 4 | Super Admin access vs Payroll/Bank restriction (3). | `SUPER_ADMIN` manages system config, RBAC, and audit logs, but has **no** raw payroll/bank access by default (separation of duties). |

---

## 2. Role × Permission Matrix

Scopes:
- `SELF` — own records only
- `TEAM` — direct reports (reporting manager / team leader)
- `DEPT` — entire department
- `BRANCH` — entire branch
- `COMPANY` — entire organization

| Module / Capability | Super Admin | HR Admin | HR Executive | Dept Manager | Team Leader | Employee | Payroll Admin |
|---|---|---|---|---|---|---|---|
| **Company & Branch Settings** | `COMPANY` (CRUD) | `COMPANY` (Read) | — | — | — | — | — |
| **Roles & Permissions Config** | `COMPANY` (CRUD) | — | — | — | — | — | — |
| **Audit Logs (Read)** | `COMPANY` | `COMPANY` (Non-payroll) | — | — | — | — | `COMPANY` (Payroll only) |
| **Employees: Directory / Profile** | `COMPANY` (Read) | `COMPANY` (CRUD) | `COMPANY` (Create/Read/Update) | `DEPT` (Read) | `TEAM` (Read) | `SELF` (Read/Limited Update) | `COMPANY` (Read) |
| **Employees: Bank & Statutory IDs** | — | `COMPANY` (CRUD, masked) | — | — | — | `SELF` (Read masked) | `COMPANY` (Read/Update) |
| **Employees: Exit / Status Change** | — | `COMPANY` (Approve/Update) | `COMPANY` (Initiate) | — | — | — | — |
| **Shifts & Holiday Calendars** | `COMPANY` (Read) | `COMPANY` (CRUD) | `COMPANY` (Read/Assign) | `DEPT` (Read/Assign) | `TEAM` (Read) | `SELF` (Read) | — |
| **Attendance: Punch IN/OUT** | — | `SELF` | `SELF` | `SELF` | `SELF` | `SELF` | `SELF` |
| **Attendance: View Logs & Daily** | — | `COMPANY` | `COMPANY` | `DEPT` | `TEAM` | `SELF` | `COMPANY` (Summary) |
| **Attendance: Regularisation Request** | — | `SELF` | `SELF` | `SELF` | `SELF` | `SELF` | `SELF` |
| **Attendance: Approve Regularisation / Movement / OT** | — | `COMPANY` (Fallback/Override) | — | `DEPT` (Not self) | `TEAM` (Not self) | — | — |
| **Attendance: Lock / Unlock Period** | — | `COMPANY` | — | — | — | — | `COMPANY` |
| **Leave: Policies & Types** | — | `COMPANY` (CRUD) | `COMPANY` (Read) | — | — | `SELF` (Read) | `COMPANY` (Read) |
| **Leave: Apply / Cancel** | — | `SELF` | `SELF` | `SELF` | `SELF` | `SELF` | `SELF` |
| **Leave: Approve / Reject** | — | `COMPANY` (Not self) | — | `DEPT` (Not self) | `TEAM` (Not self) | — | — |
| **Leave: Manual Ledger Adjustment** | — | `COMPANY` (Audited) | — | — | — | — | — |
| **Payroll: Salary Structure & Components** | — | `COMPANY` (Read/Propose) | — | — | — | `SELF` (Own CTC Read) | `COMPANY` (CRUD) |
| **Payroll: Run (Draft → Review → Approve → Lock)** | — | `COMPANY` (Review) | — | — | — | — | `COMPANY` (CRUD/Lock) |
| **Payroll: Payslips** | — | `COMPANY` (Read) | — | — | — | `SELF` (Read/Download) | `COMPANY` (Generate/Read) |
| **Reports & Exports (CSV/Excel)** | — | `COMPANY` (HR/Att/Leave) | `COMPANY` (HR/Att/Leave) | `DEPT` (Att/Leave) | `TEAM` (Att/Leave) | `SELF` (Summary) | `COMPANY` (Payroll/Att) |
| **DPDP Data Access / Erasure Requests** | `COMPANY` (Audit) | `COMPANY` (Process) | — | — | — | `SELF` (Submit/View) | — |

> **Backend Enforcement Rule:** Every endpoint resolves the authenticated `user_id` and `employee_id` from the JWT, checks `permission_code`, and applies the highest granted `scope` (`SELF < TEAM < DEPT < BRANCH < COMPANY`) in SQL/service predicates. Self-approval is always rejected with `403 FORBIDDEN`.

---

## 3. Modular Monolith Architecture

```mermaid
flowchart TB
    subgraph Clients
        Web["Web Admin (React + TS)"]
        Mobile["Mobile App (React Native + Kotlin)"]
    end

    Nginx["Nginx (HTTPS / Rate Limit / Reverse Proxy)"]
    Web --> Nginx
    Mobile --> Nginx

    subgraph Backend["Spring Boot Modular Monolith (Kotlin)"]
        API["REST Controllers + Bean Validation + OpenAPI"]
        Security["Spring Security (JWT + RBAC Scope Filter)"]
        API --> Security

        subgraph Modules["Domain Modules (Internal Interfaces)"]
            Identity["identity"]
            Org["organization"]
            Employee["employee"]
            Shift["shift_holiday"]
            Attendance["attendance"]
            Leave["leave"]
            Approval["approval"]
            Payroll["payroll"]
            Notif["notification"]
            Report["reporting"]
            Audit["audit"]
        end

        Outbox["Transactional Outbox Worker (outbox_events)"]
        Security --> Modules
        Modules --> Outbox
    end

    Nginx --> API
    Backend --> PG[("PostgreSQL 16")]
    Backend --> Redis[("Redis 7 (Sessions/Rate-limit/Cache)")]
    Backend --> S3[("S3 / MinIO (Private Docs)")]
```

---

## 4. Database ER Diagram (Mermaid)

> Note: `leave_approvals` is intentionally merged into `approval_instances` + `approval_actions` to maintain a single source of truth. `outbox_events` and `statutory_rules` are added for reliable async notifications and effective-dated India compliance.

```mermaid
erDiagram
    company ||--o{ branches : has
    company ||--o{ departments : has
    company ||--o{ designations : has
    company ||--o{ employees : employs

    branches ||--o{ employees : assigned_to
    departments ||--o{ employees : belongs_to
    designations ||--o{ employees : holds
    employees ||--o{ employees : reports_to

    employees ||--o| users : has_account
    employees ||--o{ employee_employment_history : tracks
    employees ||--o{ employee_documents : owns

    users ||--o{ refresh_tokens : holds
    users ||--o{ user_roles : assigned
    roles ||--o{ user_roles : granted
    roles ||--o{ role_permissions : has
    permissions ||--o{ role_permissions : defines

    shifts ||--o{ shift_assignments : assigned
    employees ||--o{ shift_assignments : receives
    departments ||--o{ shift_assignments : receives

    employees ||--o{ attendance_punches : records
    employees ||--o{ attendance_daily : summarizes
    attendance_daily ||--o{ attendance_breaks : contains
    attendance_daily ||--o{ outside_movements : logs
    attendance_daily ||--o{ attendance_regularization : corrects
    attendance_daily ||--o{ attendance_audit_logs : audits

    leave_types ||--o{ leave_policies : configures
    employees ||--o{ employee_leave_balances : summarizes
    leave_types ||--o{ employee_leave_balances : typed_by
    employees ||--o{ leave_transactions : ledger
    leave_types ||--o{ leave_transactions : typed_by
    employees ||--o{ leave_requests : submits
    leave_types ||--o{ leave_requests : requests

    holiday_calendars ||--o{ holidays : contains
    branches ||--o{ holiday_calendars : uses

    approval_workflows ||--o{ approval_steps : defines
    approval_workflows ||--o{ approval_instances : instantiates
    approval_instances ||--o{ approval_actions : logs

    salary_structures ||--o{ employee_salary_components : templates
    employees ||--o{ employee_salary_components : has_comp
    payroll_runs ||--o{ payroll_entries : contains
    employees ||--o{ payroll_entries : paid_in
    payroll_entries ||--o| payslips : generates

    users ||--o{ notifications : receives
    users ||--o{ audit_logs : performs
```

---

## 5. Attendance State & Calculation Rules

```mermaid
flowchart TD
    Start(["Raw Punch Received (server_time, client_event_id)"]) --> Idem{"Duplicate client_event_id?"}
    Idem -- Yes --> ReturnExisting["Return 200 OK (Idempotent)"]
    Idem -- No --> Seq{"Valid IN/OUT Sequence?"}
    Seq -- No --> Reject422["Reject 422 INVALID_PUNCH_SEQUENCE"]
    Seq -- Yes --> SavePunch["Append to attendance_punches (Immutable)"]
    SavePunch --> Offline{"Offline punch?"}
    Offline -- Yes --> FlagOffline["Add flag OFFLINE_REVIEW"]
    Offline -- No --> EvalDay
    FlagOffline --> EvalDay

    EvalDay["Evaluate Business Date (Shift Start Date in Branch TZ)"] --> HasOut{"Every IN has matching OUT?"}
    HasOut -- No --> Pending["Status = PENDING, Flag = MISSING_PUNCH"]
    HasOut -- Yes --> CalcNet["Compute Net Minutes (Actual Intervals or First-IN/Last-OUT)"]
    CalcNet --> Breaks["Classify Gaps: Lunch <=60m paid, Excess/Personal deducted, Approved Official/Client/Bank counted"]
    Breaks --> Threshold{"Net Worked Minutes?"}

    Threshold -- ">= 540m (9h)" --> Present["Status = PRESENT"]
    Threshold -- "420m..539m (7h..9h)" --> Inc["Status = PRESENT + Flag INCOMPLETE_HOURS"]
    Threshold -- "270m..419m (4.5h..7h)" --> Half["Status = HALF_DAY"]
    Threshold -- "< 270m (<4.5h)" --> Absent["Status = ABSENT"]

    Present --> OT{"Net > Required + 30m AND Approved?"}
    OT -- Yes --> FlagOT["Add Flag OVERTIME"]
    OT -- No --> Done(["Persist attendance_daily"])
    FlagOT --> Done
    Inc --> Done
    Half --> Done
    Absent --> Done
    Pending --> Done
```

---

## 6. API Conventions

- **Base Path:** `/api/v1` (OpenAPI 3.1 served at `/api/v1/openapi.json` and Swagger UI in dev only).
- **Authentication:** `Authorization: Bearer <short_lived_jwt>` (15 min TTL). Refresh tokens are `HttpOnly; Secure; SameSite=Strict` cookies on Web and encrypted secure storage on Mobile, rotated on every use with reuse detection.
- **Idempotency:** Mutating endpoints that may retry (especially `POST /api/v1/attendance/punches`) require a UUID `clientEventId` (or `Idempotency-Key` header).
- **Timestamps & Dates:**
  - Instants in ISO-8601 UTC (`2026-12-13T03:45:00Z`).
  - Business dates in `YYYY-MM-DD` (`2026-12-13`).
- **Money:** Serialized as decimal strings or JSON numbers with 2 decimal places (`NUMERIC(14,2)` / `BigDecimal`), currency `INR`.
- **Pagination:** Cursor or page-based `?page=0&size=20&sort=createdAt,desc` returning:
  ```json
  {
    "items": [],
    "page": 0,
    "size": 20,
    "totalItems": 120,
    "totalPages": 6
  }
  ```
- **Error Format:** RFC 9457 `application/problem+json`:
  ```json
  {
    "type": "https://hrms.internal/errors/invalid-punch-sequence",
    "title": "Invalid Punch Sequence",
    "status": 422,
    "detail": "Cannot record OUT punch without an open IN punch.",
    "code": "INVALID_PUNCH_SEQUENCE",
    "traceId": "4f8c9a12e3b1"
  }
  ```
- **Security Headers & Rate Limiting:** Nginx + Redis rate-limit login, punch, and export endpoints; no PII/salary data in logs.

---

## 7. Monorepo Folder Structure

```text
HRMS/
├── .github/
│   └── workflows/
│       └── ci.yml
├── .env.example
├── .gitignore
├── docker-compose.yml
├── PROGRESS.md
├── DECISIONS.md
├── RULES.md
├── docs/
│   └── phase-1-architecture.md
├── infra/
│   ├── nginx/
│   └── postgres/
│       └── init/
├── backend/                  # Kotlin + Spring Boot modular monolith (Phase 2+)
│   └── src/
│       ├── main/kotlin/com/company/hrms/
│       │   ├── identity/
│       │   ├── organization/
│       │   ├── employee/
│       │   ├── shift/
│       │   ├── attendance/
│       │   ├── leave/
│       │   ├── approval/
│       │   ├── payroll/
│       │   ├── notification/
│       │   ├── reporting/
│       │   └── audit/
│       └── main/resources/db/migration/
├── web/                      # React + TypeScript Web Admin (Phase 2+)
└── mobile/                   # React Native + TypeScript + Kotlin Android (Phase 2+)
```

