# Business Rules (`RULES.md`)

> **Status:** Effective-dated defaults for Phase 1. All policies are configurable in the database and effective-dated so past/locked days are never silently altered.
> **Company Defaults:** India | State: Maharashtra | Time Zone: `Asia/Kolkata` | Working Week: Monday–Friday | Leave Year: April–March.

---

## 1. Flexible Hours & Shift Calculation

1. **Standard Flexible Window (Default Policy):**
   - Check-in window: `09:00` to `10:30` (`Asia/Kolkata`).
   - Required net time: `9 hours` (540 minutes), which includes a paid lunch of up to `60 minutes`.
   - Formula:
     $$\text{Expected Exit} = \text{Counted Start} + \text{Required Net Minutes} + \text{Deductible Break Minutes}$$
   - **Early check-in (`< 09:00`):** Raw punch timestamp is stored as-is, but `Counted Start` is clamped to `09:00`.
   - **Late check-in (`> 10:30`):** Accepted, `Counted Start` is the actual check-in time, and the day is flagged `LATE`.
   - **Latest normal departure:** `19:30` is a normal latest departure for a `10:30` start with zero deductible breaks — not a hard stop. Deductible breaks push Expected Exit past `19:30`.
   - **Examples (0 deductible breaks):**
     - `09:00` → `18:00`
     - `09:15` → `18:15`
     - `09:30` → `18:30`
     - `10:00` → `19:00`
     - `10:30` → `19:30`
   - **Example (with deductible break):**
     - `09:15` check-in + `30 min` personal outing → Expected Exit `18:45`.

2. **Paid Lunch vs Deductible Breaks:**
   - Up to `60 minutes` of `LUNCH` gap is paid and does not extend Expected Exit.
   - Any `LUNCH` duration exceeding `60 minutes` (`lunch_minutes - 60`) is treated as deductible.

---

## 2. Punches & Outside Movements

1. **Append-only Raw Punches:**
   - `attendance_punches` is strictly append-only. Raw punches are never updated or deleted.
   - Every punch carries a `client_event_id` (UUID) for idempotency so network retries never create duplicates.
   - **Server time** (`timestamptz` UTC) is the authority.
   - **Offline punches:** Stored with both `device_time` and `server_time` (received time) and flagged `OFFLINE_REVIEW` for HR/manager review.
2. **Sequence Validation:**
   - Reject invalid sequences (e.g., `OUT` without a prior `IN`, or duplicate consecutive `IN`/`OUT` beyond idempotency).
3. **Calculation Modes (Policy-Configurable):**
   - **Actual IN/OUT Intervals (Default):** Sums valid `IN -> OUT` intervals, adding approved work movements and subtracting deductible breaks.
   - **First-IN / Last-OUT:** Uses `Last_OUT - First_IN` minus explicitly logged deductible/unapproved breaks.
4. **Gap / Movement Classification:**
   - Every `OUT -> IN` gap is classified as one of:
     - `LUNCH` (paid up to 60 min/day)
     - `PERSONAL` (deducted)
     - `OFFICIAL_WORK` (counts as work after manager approval)
     - `CLIENT_VISIT` (counts as work after manager approval)
     - `BANK_WORK` (company bank work; counts as work after manager approval)
     - `MEDICAL` (deducted unless approved)
     - `OTHER` (deducted unless approved)
   - HR can configure a daily allowed duration per movement type.
   - A temporary exit (`OUT`) never marks an employee `ABSENT` by itself.

---

## 3. Day Result: Status vs Flags

**Status** (mutually exclusive) is kept strictly separate from **Flags** (zero or more per day):

- **Statuses:** `PRESENT`, `HALF_DAY`, `ABSENT`, `LEAVE`, `HOLIDAY`, `WEEKLY_OFF`, `PENDING`
- **Flags:** `LATE`, `EARLY_DEPARTURE`, `INCOMPLETE_HOURS`, `OVERTIME`, `MISSING_PUNCH`, `OFFLINE_REVIEW`, `REGULARIZED`

### Thresholds (Default 9h Policy)
| Net Worked Time | Status | Flags |
|---|---|---|
| `>= 9h` (540 min) | `PRESENT` | `OVERTIME` if `> 9h 30m` (570 min) and approved |
| `7h` to `< 9h` (420–539 min) | `PRESENT` | `INCOMPLETE_HOURS` (+ `EARLY_DEPARTURE` if exited before Expected Exit) |
| `4.5h` to `< 7h` (270–419 min) | `HALF_DAY` | `INCOMPLETE_HOURS` (if applicable) |
| `< 4.5h` (< 270 min) | `ABSENT` | — |
| Missing `OUT` punch | `PENDING` | `MISSING_PUNCH` (never invent an `OUT` time) |

- **Overtime:** Counts only beyond `30 extra minutes` (`> required_net + 30 min`) and requires manager/HR approval.

---

## 4. Edge Cases & Regularisation

1. **Night Shift:** The attendance `business_date` is the **shift start date**. Each shift defines its valid punch window (crossing midnight).
2. **Regularisation:** Adds an immutable correction record (`attendance_regularization`), recalculates `attendance_daily`, preserves full audit history, and notifies the employee.
3. **Policy/Shift Changes:** Changing a shift or attendance policy uses `effective_from` / `effective_to` dates and never silently recalculates past or payroll-locked days.

---

## 5. Leave Management

1. **Leave Year:** April 1 to March 31.
2. **Types:** Casual (`CL`), Sick (`SL`), Earned (`EL`), Privilege (`PL`), Comp Off (`CO`), Loss of Pay (`LOP`), Maternity (`ML`), Paternity (`PAT`), Optional Holiday (`OH`), plus custom types.
3. **Configurable Policy Attributes:** Annual allocation, monthly accrual, opening balance, carry forward limit, expiry, max consecutive days, minimum notice period, probation restrictions, notice-period restrictions, half-day support, sandwich rule (**default OFF**), encashment, negative balance allowance.
4. **Ledger as Source of Truth:**
   - `leave_transactions` is the append-only source of truth (`OPENING`, `ACCRUAL`, `DEBIT`, `REVERSAL`, `CARRY_FORWARD`, `EXPIRY`, `ADJUSTMENT`, `ENCASHMENT`).
   - `employee_leave_balances` is a rebuildable summary table updated transactionally.
   - Pending requests reserve balance; database transactions + pessimistic/row-level locking prevent date overlaps and double deductions.

---

## 6. Reusable Approval Engine

- Single workflow engine used for: `LEAVE_REQUEST`, `REGULARIZATION`, `OUTSIDE_MOVEMENT`, `OVERTIME`, `SHIFT_CHANGE`, `DOCUMENT_REQUEST`.
- Supports: Direct Manager, HR Only, Multi-level, Conditional, Auto-approval, Rejection comments, Delegation, Reminders, Full Audit History.
- **Self-approval is strictly forbidden** (enforced in backend service layer).
- **Snapshot:** Each `approval_instances` record snapshots the workflow steps at submission time so future workflow edits do not mutate in-flight requests.

---

## 7. India Compliance & Privacy (VERIFY before go-live)

- **Labour Codes & Maharashtra Rules (VERIFY):** Apply the 4 Labour Codes wage definition (affecting PF and gratuity) and Maharashtra Shops & Establishments daily/weekly hour limits; warn HR if a shift policy exceeds statutory limits.
- **Statutory Rates (VERIFY):** PF, ESI, Maharashtra Professional Tax (PT), and TDS are stored as effective-dated configuration tables, never hardcoded constants.
- **DPDP Act 2023 & DPDP Rules 2025 (VERIFY):** Consent notice, purpose limitation, data retention, access/correction workflows, and breach response readiness (main duties apply from 13 May 2027).
- **Location & Biometrics:** Capture GPS coordinates **only** at the moment of punch and **only** if policy allows it. Zero background tracking. Never store raw biometric templates (device-local OS biometric prompt only).

