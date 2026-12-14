# Project Progress (`PROGRESS.md`)

## Done (All 8 Phases Implemented)
- **Phase 1:** Architecture, Role × Permission Matrix, Mermaid ER & Attendance flowcharts, API conventions, Docker dev setup, GitHub Actions CI.
- **Phase 2:** Login (JWT + rotating refresh tokens with reuse detection), RBAC scope enforcement, hash-chained Audit Logs, Organization & Employee Management (API + Web + Mobile Login/Profile).
- **Phase 3:** Reusable Approval Engine (workflow snapshots, no self-approval, delegation), Outbox + In-App Notifications, Shifts & Assignments (with India hour-limit compliance warnings), Holiday Calendars.
- **Phase 4:** Attendance (append-only punches with `clientEventId` idempotency, 09:00–10:30 flexible window, paid lunch up to 60m, deductible breaks, outside movements, regularisation, night shifts, Mobile + Web screens).
- **Phase 5:** Leave Management (April–March leave year, append-only `leave_transactions` ledger, pessimistic locking on `employee_leave_balances`, accrual/reversal/cancellation, Mobile + Web screens, wired into `AttendanceService`).
- **Phase 6:** Workforce & Attendance Dashboards + CSV Export with formula-injection protection (`ReportingService`, `ReportingController`, Web `DashboardPage`).
- **Phase 7:** Payroll (`statutory_rules` effective-dated config for PF/ESI/PT_MH/TDS, `BigDecimal`/`NUMERIC`, `DRAFT -> REVIEW -> APPROVED -> LOCKED` runs, LOP & OT calculation, payslip publishing, Web `PayrollPage`).
- **Phase 8:** Production `docker-compose.prod.yml`, `infra/nginx/prod.conf` (TLS + rate limiting + security headers), `backup.sh` & `restore_drill.sh`, `docs/DEPLOYMENT.md`.

## Pending Execution on Networked / Docker Host
- Run `gradle test` in `backend/` (unit + Testcontainers PostgreSQL integration tests).
- Run `npm install && npm run typecheck && npm run build` in `web/` and `mobile/`.
- Run `docker-compose up --build -d` and execute `./infra/scripts/backup.sh` + `./infra/scripts/restore_drill.sh`.
