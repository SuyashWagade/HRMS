-- V7: India Statutory Rules (Effective-Dated), Salary Structures, Payroll Runs, Entries, Payslips

CREATE TABLE statutory_rules (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    rule_code VARCHAR(50) NOT NULL, -- PF, ESI, PT_MH, TDS
    state_name VARCHAR(100),
    effective_from DATE NOT NULL,
    effective_to DATE,
    config_json JSONB NOT NULL,
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (company_id, rule_code, effective_from)
);

-- Seed effective-dated India/Maharashtra statutory placeholders (VERIFY with CA/legal before go-live)
INSERT INTO statutory_rules (company_id, rule_code, state_name, effective_from, config_json, notes) VALUES
    (
        '00000000-0000-0000-0000-000000000001',
        'PF',
        NULL,
        '2026-04-01',
        '{"employeeRate": 0.12, "employerRate": 0.12, "wageCeiling": 15000.00}'::jsonb,
        'VERIFY: EPF rate & statutory wage ceiling under Labour Codes'
    ),
    (
        '00000000-0000-0000-0000-000000000001',
        'ESI',
        NULL,
        '2026-04-01',
        '{"employeeRate": 0.0075, "employerRate": 0.0325, "grossCeiling": 21000.00}'::jsonb,
        'VERIFY: ESIC rate & gross salary ceiling'
    ),
    (
        '00000000-0000-0000-0000-000000000001',
        'PT_MH',
        'Maharashtra',
        '2026-04-01',
        '{"slabs": [{"min": 0, "max": 7500, "amount": 0}, {"min": 7500.01, "max": 10000, "amount": 175}, {"min": 10000.01, "max": 99999999, "amount": 200, "februaryAmount": 300}]}'::jsonb,
        'VERIFY: Maharashtra Professional Tax monthly slabs'
    );

CREATE TABLE salary_structures (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    code VARCHAR(32) NOT NULL,
    name VARCHAR(120) NOT NULL,
    description TEXT,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (company_id, code)
);

CREATE TABLE employee_salary_components (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    employee_id UUID NOT NULL REFERENCES employees(id) ON DELETE CASCADE,
    structure_id UUID REFERENCES salary_structures(id) ON DELETE SET NULL,
    effective_from DATE NOT NULL,
    effective_to DATE,
    monthly_basic NUMERIC(14, 2) NOT NULL CHECK (monthly_basic >= 0),
    monthly_hra NUMERIC(14, 2) NOT NULL DEFAULT 0 CHECK (monthly_hra >= 0),
    monthly_special_allowance NUMERIC(14, 2) NOT NULL DEFAULT 0 CHECK (monthly_special_allowance >= 0),
    monthly_other_allowance NUMERIC(14, 2) NOT NULL DEFAULT 0 CHECK (monthly_other_allowance >= 0),
    pf_applicable BOOLEAN NOT NULL DEFAULT TRUE,
    esi_applicable BOOLEAN NOT NULL DEFAULT FALSE,
    pt_applicable BOOLEAN NOT NULL DEFAULT TRUE,
    monthly_tds_override NUMERIC(14, 2) NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (employee_id, effective_from)
);

CREATE TABLE payroll_runs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    year INT NOT NULL,
    month SMALLINT NOT NULL CHECK (month BETWEEN 1 AND 12),
    status VARCHAR(24) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'REVIEW', 'APPROVED', 'LOCKED')),
    total_gross NUMERIC(16, 2) NOT NULL DEFAULT 0,
    total_deductions NUMERIC(16, 2) NOT NULL DEFAULT 0,
    total_net NUMERIC(16, 2) NOT NULL DEFAULT 0,
    created_by_user_id UUID REFERENCES users(id),
    approved_by_user_id UUID REFERENCES users(id),
    locked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (company_id, year, month)
);

CREATE TABLE payroll_entries (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    payroll_run_id UUID NOT NULL REFERENCES payroll_runs(id) ON DELETE CASCADE,
    employee_id UUID NOT NULL REFERENCES employees(id) ON DELETE RESTRICT,
    payable_days NUMERIC(5, 2) NOT NULL,
    lop_days NUMERIC(5, 2) NOT NULL DEFAULT 0,
    overtime_minutes INT NOT NULL DEFAULT 0,
    basic_earned NUMERIC(14, 2) NOT NULL,
    hra_earned NUMERIC(14, 2) NOT NULL,
    allowances_earned NUMERIC(14, 2) NOT NULL,
    overtime_pay NUMERIC(14, 2) NOT NULL DEFAULT 0,
    gross_earned NUMERIC(14, 2) NOT NULL,
    pf_employee NUMERIC(14, 2) NOT NULL DEFAULT 0,
    pf_employer NUMERIC(14, 2) NOT NULL DEFAULT 0,
    esi_employee NUMERIC(14, 2) NOT NULL DEFAULT 0,
    professional_tax NUMERIC(14, 2) NOT NULL DEFAULT 0,
    tds NUMERIC(14, 2) NOT NULL DEFAULT 0,
    lop_deduction NUMERIC(14, 2) NOT NULL DEFAULT 0,
    total_deductions NUMERIC(14, 2) NOT NULL,
    net_pay NUMERIC(14, 2) NOT NULL,
    UNIQUE (payroll_run_id, employee_id)
);

CREATE TABLE payslips (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    payroll_entry_id UUID NOT NULL UNIQUE REFERENCES payroll_entries(id) ON DELETE CASCADE,
    employee_id UUID NOT NULL REFERENCES employees(id) ON DELETE CASCADE,
    year INT NOT NULL,
    month SMALLINT NOT NULL,
    payslip_number VARCHAR(64) NOT NULL UNIQUE,
    published_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Phase 7 Permissions
INSERT INTO permissions (code, module, action, description) VALUES
    ('PAYROLL_READ', 'PAYROLL', 'READ', 'View payroll runs and entries'),
    ('PAYROLL_WRITE', 'PAYROLL', 'WRITE', 'Create salary structures and draft/review payroll runs'),
    ('PAYROLL_LOCK', 'PAYROLL', 'LOCK', 'Approve and lock payroll runs (immutable)'),
    ('PAYSLIP_READ', 'PAYROLL', 'PAYSLIP_READ', 'View and download payslips');

INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id, 'COMPANY'
FROM roles r, permissions p
WHERE r.code = 'PAYROLL_ADMIN'
  AND p.code IN ('PAYROLL_READ', 'PAYROLL_WRITE', 'PAYROLL_LOCK', 'PAYSLIP_READ');

INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id, 'COMPANY'
FROM roles r, permissions p
WHERE r.code = 'HR_ADMIN'
  AND p.code IN ('PAYROLL_READ', 'PAYSLIP_READ');

INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id, 'SELF'
FROM roles r, permissions p
WHERE r.code IN ('EMPLOYEE', 'TEAM_LEADER', 'DEPT_MANAGER', 'HR_EXECUTIVE')
  AND p.code = 'PAYSLIP_READ';

