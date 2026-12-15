-- V5: Attendance Policies, Append-Only Punches, Daily Summary, Breaks, Movements, Regularisation, Audit

CREATE TABLE attendance_policies (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    name VARCHAR(120) NOT NULL,
    calculation_mode VARCHAR(32) NOT NULL DEFAULT 'ACTUAL_INTERVALS'
        CHECK (calculation_mode IN ('ACTUAL_INTERVALS', 'FIRST_IN_LAST_OUT')),
    overtime_threshold_minutes INT NOT NULL DEFAULT 30 CHECK (overtime_threshold_minutes >= 0),
    allow_location_capture BOOLEAN NOT NULL DEFAULT FALSE,
    movement_limits_json JSONB NOT NULL DEFAULT '{"LUNCH":60,"PERSONAL":60,"OFFICIAL_WORK":480,"CLIENT_VISIT":480,"BANK_WORK":240,"MEDICAL":120,"OTHER":60}'::jsonb,
    effective_from DATE NOT NULL DEFAULT CURRENT_DATE,
    effective_to DATE,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE attendance_punches (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    employee_id UUID NOT NULL REFERENCES employees(id) ON DELETE CASCADE,
    business_date DATE NOT NULL,
    punch_type VARCHAR(10) NOT NULL CHECK (punch_type IN ('IN', 'OUT')),
    server_time TIMESTAMPTZ NOT NULL,
    device_time TIMESTAMPTZ,
    is_offline BOOLEAN NOT NULL DEFAULT FALSE,
    client_event_id UUID NOT NULL UNIQUE,
    source VARCHAR(32) NOT NULL DEFAULT 'MOBILE' CHECK (source IN ('MOBILE', 'WEB', 'BIOMETRIC_DEVICE', 'REGULARIZATION')),
    latitude NUMERIC(10, 7),
    longitude NUMERIC(10, 7),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_punches_emp_date ON attendance_punches(employee_id, business_date, server_time ASC);

CREATE TABLE attendance_daily (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    employee_id UUID NOT NULL REFERENCES employees(id) ON DELETE CASCADE,
    business_date DATE NOT NULL,
    shift_id UUID REFERENCES shifts(id),
    policy_id UUID REFERENCES attendance_policies(id),
    status VARCHAR(32) NOT NULL CHECK (status IN ('PRESENT', 'HALF_DAY', 'ABSENT', 'LEAVE', 'HOLIDAY', 'WEEKLY_OFF', 'PENDING')),
    flags JSONB NOT NULL DEFAULT '[]'::jsonb,
    first_in_time TIMESTAMPTZ,
    last_out_time TIMESTAMPTZ,
    counted_start_time TIMESTAMPTZ,
    expected_exit_time TIMESTAMPTZ,
    gross_minutes INT NOT NULL DEFAULT 0,
    net_worked_minutes INT NOT NULL DEFAULT 0,
    paid_lunch_minutes INT NOT NULL DEFAULT 0,
    deductible_break_minutes INT NOT NULL DEFAULT 0,
    approved_movement_minutes INT NOT NULL DEFAULT 0,
    overtime_minutes INT NOT NULL DEFAULT 0,
    overtime_approved BOOLEAN NOT NULL DEFAULT FALSE,
    is_locked BOOLEAN NOT NULL DEFAULT FALSE,
    calculated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (employee_id, business_date)
);

CREATE INDEX idx_att_daily_date_status ON attendance_daily(business_date, status);
CREATE INDEX idx_att_daily_emp_date ON attendance_daily(employee_id, business_date DESC);

CREATE TABLE attendance_breaks (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    daily_id UUID NOT NULL REFERENCES attendance_daily(id) ON DELETE CASCADE,
    employee_id UUID NOT NULL REFERENCES employees(id) ON DELETE CASCADE,
    business_date DATE NOT NULL,
    out_time TIMESTAMPTZ NOT NULL,
    in_time TIMESTAMPTZ,
    duration_minutes INT NOT NULL DEFAULT 0,
    break_type VARCHAR(32) NOT NULL CHECK (break_type IN ('LUNCH', 'PERSONAL', 'OFFICIAL_WORK', 'CLIENT_VISIT', 'BANK_WORK', 'MEDICAL', 'OTHER')),
    is_deductible BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE outside_movements (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    employee_id UUID NOT NULL REFERENCES employees(id) ON DELETE CASCADE,
    daily_id UUID REFERENCES attendance_daily(id) ON DELETE SET NULL,
    business_date DATE NOT NULL,
    movement_type VARCHAR(32) NOT NULL CHECK (movement_type IN ('OFFICIAL_WORK', 'CLIENT_VISIT', 'BANK_WORK', 'MEDICAL', 'PERSONAL', 'OTHER')),
    out_time TIMESTAMPTZ NOT NULL,
    in_time TIMESTAMPTZ,
    duration_minutes INT NOT NULL DEFAULT 0,
    reason TEXT NOT NULL,
    approval_status VARCHAR(24) NOT NULL DEFAULT 'PENDING' CHECK (approval_status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE attendance_regularization (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    employee_id UUID NOT NULL REFERENCES employees(id) ON DELETE CASCADE,
    daily_id UUID REFERENCES attendance_daily(id) ON DELETE SET NULL,
    business_date DATE NOT NULL,
    requested_in_time TIMESTAMPTZ,
    requested_out_time TIMESTAMPTZ,
    reason TEXT NOT NULL,
    approval_status VARCHAR(24) NOT NULL DEFAULT 'PENDING' CHECK (approval_status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE attendance_audit_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    daily_id UUID NOT NULL REFERENCES attendance_daily(id) ON DELETE CASCADE,
    actor_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    event_type VARCHAR(64) NOT NULL,
    previous_status VARCHAR(32),
    new_status VARCHAR(32),
    previous_net_minutes INT,
    new_net_minutes INT,
    details JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Seed Default Attendance Policy
INSERT INTO attendance_policies (
    id, company_id, name, calculation_mode, overtime_threshold_minutes, allow_location_capture, effective_from
) VALUES (
    '00000000-0000-0000-0000-000000000501',
    '00000000-0000-0000-0000-000000000001',
    'Default Flexible Policy (Actual Intervals)',
    'ACTUAL_INTERVALS',
    30,
    FALSE,
    '2026-01-01'
);

-- Phase 4 Permissions
INSERT INTO permissions (code, module, action, description) VALUES
    ('ATTENDANCE_PUNCH', 'ATTENDANCE', 'PUNCH', 'Record IN/OUT attendance punches'),
    ('ATTENDANCE_READ', 'ATTENDANCE', 'READ', 'View attendance logs and daily summaries'),
    ('ATTENDANCE_REGULARIZE', 'ATTENDANCE', 'REGULARIZE', 'Submit regularisation and outside movement requests'),
    ('ATTENDANCE_POLICY_WRITE', 'ATTENDANCE', 'POLICY_WRITE', 'Configure attendance policies and lock periods');

INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id, 'COMPANY'
FROM roles r, permissions p
WHERE r.code = 'HR_ADMIN'
  AND p.code IN ('ATTENDANCE_PUNCH', 'ATTENDANCE_READ', 'ATTENDANCE_REGULARIZE', 'ATTENDANCE_POLICY_WRITE');

INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id, 'COMPANY'
FROM roles r, permissions p
WHERE r.code = 'HR_EXECUTIVE'
  AND p.code IN ('ATTENDANCE_PUNCH', 'ATTENDANCE_READ', 'ATTENDANCE_REGULARIZE');

INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id,
       CASE WHEN p.code IN ('ATTENDANCE_PUNCH', 'ATTENDANCE_REGULARIZE') THEN 'SELF' ELSE 'DEPT' END
FROM roles r, permissions p
WHERE r.code = 'DEPT_MANAGER'
  AND p.code IN ('ATTENDANCE_PUNCH', 'ATTENDANCE_READ', 'ATTENDANCE_REGULARIZE');

INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id,
       CASE WHEN p.code IN ('ATTENDANCE_PUNCH', 'ATTENDANCE_REGULARIZE') THEN 'SELF' ELSE 'TEAM' END
FROM roles r, permissions p
WHERE r.code = 'TEAM_LEADER'
  AND p.code IN ('ATTENDANCE_PUNCH', 'ATTENDANCE_READ', 'ATTENDANCE_REGULARIZE');

INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id, 'SELF'
FROM roles r, permissions p
WHERE r.code IN ('EMPLOYEE', 'PAYROLL_ADMIN')
  AND p.code IN ('ATTENDANCE_PUNCH', 'ATTENDANCE_READ', 'ATTENDANCE_REGULARIZE');

