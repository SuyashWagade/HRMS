-- V6: Leave Types, Policies, Ledger, Balances, Requests, and Phase 5 Permissions

CREATE TABLE leave_types (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    code VARCHAR(24) NOT NULL,
    name VARCHAR(100) NOT NULL,
    is_paid BOOLEAN NOT NULL DEFAULT TRUE,
    is_system BOOLEAN NOT NULL DEFAULT TRUE,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (company_id, code)
);

CREATE TABLE leave_policies (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    leave_type_id UUID NOT NULL REFERENCES leave_types(id) ON DELETE CASCADE,
    leave_year_start_month SMALLINT NOT NULL DEFAULT 4,
    annual_allocation NUMERIC(6, 2) NOT NULL DEFAULT 0,
    monthly_accrual NUMERIC(6, 2) NOT NULL DEFAULT 0,
    max_carry_forward NUMERIC(6, 2) NOT NULL DEFAULT 0,
    carry_forward_expiry_months INT,
    max_consecutive_days INT,
    min_notice_days INT NOT NULL DEFAULT 0,
    allow_during_probation BOOLEAN NOT NULL DEFAULT FALSE,
    allow_during_notice_period BOOLEAN NOT NULL DEFAULT FALSE,
    allow_half_day BOOLEAN NOT NULL DEFAULT TRUE,
    sandwich_rule_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    allow_encashment BOOLEAN NOT NULL DEFAULT FALSE,
    allow_negative_balance BOOLEAN NOT NULL DEFAULT FALSE,
    effective_from DATE NOT NULL DEFAULT '2026-04-01',
    effective_to DATE,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE employee_leave_balances (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    employee_id UUID NOT NULL REFERENCES employees(id) ON DELETE CASCADE,
    leave_type_id UUID NOT NULL REFERENCES leave_types(id) ON DELETE CASCADE,
    leave_year INT NOT NULL, -- e.g. 2026 for Apr 2026 - Mar 2027
    opening_days NUMERIC(7, 2) NOT NULL DEFAULT 0,
    accrued_days NUMERIC(7, 2) NOT NULL DEFAULT 0,
    carried_forward_days NUMERIC(7, 2) NOT NULL DEFAULT 0,
    used_days NUMERIC(7, 2) NOT NULL DEFAULT 0,
    reserved_days NUMERIC(7, 2) NOT NULL DEFAULT 0,
    adjusted_days NUMERIC(7, 2) NOT NULL DEFAULT 0,
    available_days NUMERIC(7, 2) NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (employee_id, leave_type_id, leave_year)
);

CREATE TABLE leave_transactions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    employee_id UUID NOT NULL REFERENCES employees(id) ON DELETE CASCADE,
    leave_type_id UUID NOT NULL REFERENCES leave_types(id) ON DELETE CASCADE,
    leave_year INT NOT NULL,
    txn_type VARCHAR(32) NOT NULL CHECK (
        txn_type IN ('OPENING', 'ACCRUAL', 'DEBIT', 'REVERSAL', 'CARRY_FORWARD', 'EXPIRY', 'ADJUSTMENT', 'ENCASHMENT')
    ),
    days NUMERIC(7, 2) NOT NULL,
    reference_id UUID,
    remarks TEXT,
    created_by_user_id UUID REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_leave_txn_emp ON leave_transactions(employee_id, leave_type_id, leave_year, created_at ASC);

CREATE TABLE leave_requests (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    employee_id UUID NOT NULL REFERENCES employees(id) ON DELETE CASCADE,
    leave_type_id UUID NOT NULL REFERENCES leave_types(id) ON DELETE RESTRICT,
    leave_year INT NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    is_half_day BOOLEAN NOT NULL DEFAULT FALSE,
    half_day_session VARCHAR(16) CHECK (half_day_session IN ('FIRST_HALF', 'SECOND_HALF')),
    total_days NUMERIC(6, 2) NOT NULL CHECK (total_days > 0),
    reason TEXT NOT NULL,
    attachment_key VARCHAR(512),
    status VARCHAR(24) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (end_date >= start_date)
);

CREATE INDEX idx_leave_req_emp_dates ON leave_requests(employee_id, start_date, end_date);

-- Seed Default Leave Types & Policies (April-March)
INSERT INTO leave_types (id, company_id, code, name, is_paid) VALUES
    ('00000000-0000-0000-0000-000000000601', '00000000-0000-0000-0000-000000000001', 'CL', 'Casual Leave', TRUE),
    ('00000000-0000-0000-0000-000000000602', '00000000-0000-0000-0000-000000000001', 'SL', 'Sick Leave', TRUE),
    ('00000000-0000-0000-0000-000000000603', '00000000-0000-0000-0000-000000000001', 'EL', 'Earned Leave', TRUE),
    ('00000000-0000-0000-0000-000000000604', '00000000-0000-0000-0000-000000000001', 'PL', 'Privilege Leave', TRUE),
    ('00000000-0000-0000-0000-000000000605', '00000000-0000-0000-0000-000000000001', 'CO', 'Comp Off', TRUE),
    ('00000000-0000-0000-0000-000000000606', '00000000-0000-0000-0000-000000000001', 'LOP', 'Loss of Pay', FALSE),
    ('00000000-0000-0000-0000-000000000607', '00000000-0000-0000-0000-000000000001', 'ML', 'Maternity Leave', TRUE),
    ('00000000-0000-0000-0000-000000000608', '00000000-0000-0000-0000-000000000001', 'PAT', 'Paternity Leave', TRUE),
    ('00000000-0000-0000-0000-000000000609', '00000000-0000-0000-0000-000000000001', 'OH', 'Optional Holiday', TRUE);

INSERT INTO leave_policies (company_id, leave_type_id, annual_allocation, monthly_accrual, max_carry_forward, allow_during_probation, allow_negative_balance) VALUES
    ('00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000601', 12.00, 1.00, 0.00, TRUE, FALSE),
    ('00000000-0000-0000-0000-000000000602', '00000000-0000-0000-0000-000000000602', 12.00, 1.00, 0.00, TRUE, FALSE),
    ('00000000-0000-0000-0000-000000000603', '00000000-0000-0000-0000-000000000603', 15.00, 1.25, 30.00, FALSE, FALSE),
    ('00000000-0000-0000-0000-000000000606', '00000000-0000-0000-0000-000000000606', 0.00, 0.00, 0.00, TRUE, TRUE);

-- Phase 5 Permissions
INSERT INTO permissions (code, module, action, description) VALUES
    ('LEAVE_READ', 'LEAVE', 'READ', 'View leave balances, ledger, and requests'),
    ('LEAVE_APPLY', 'LEAVE', 'APPLY', 'Apply for and cancel own leave'),
    ('LEAVE_POLICY_WRITE', 'LEAVE', 'POLICY_WRITE', 'Configure leave types and policies'),
    ('LEAVE_ADJUST', 'LEAVE', 'ADJUST', 'Adjust leave ledger, run accrual and carry forward');

INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id, 'COMPANY'
FROM roles r, permissions p
WHERE r.code = 'HR_ADMIN'
  AND p.code IN ('LEAVE_READ', 'LEAVE_APPLY', 'LEAVE_POLICY_WRITE', 'LEAVE_ADJUST');

INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id,
       CASE WHEN p.code = 'LEAVE_APPLY' THEN 'SELF' ELSE 'COMPANY' END
FROM roles r, permissions p
WHERE r.code = 'HR_EXECUTIVE'
  AND p.code IN ('LEAVE_READ', 'LEAVE_APPLY');

INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id,
       CASE WHEN p.code = 'LEAVE_APPLY' THEN 'SELF' ELSE 'DEPT' END
FROM roles r, permissions p
WHERE r.code = 'DEPT_MANAGER'
  AND p.code IN ('LEAVE_READ', 'LEAVE_APPLY');

INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id,
       CASE WHEN p.code = 'LEAVE_APPLY' THEN 'SELF' ELSE 'TEAM' END
FROM roles r, permissions p
WHERE r.code = 'TEAM_LEADER'
  AND p.code IN ('LEAVE_READ', 'LEAVE_APPLY');

INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id, 'SELF'
FROM roles r, permissions p
WHERE r.code IN ('EMPLOYEE', 'PAYROLL_ADMIN')
  AND p.code IN ('LEAVE_READ', 'LEAVE_APPLY');

