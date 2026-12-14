-- V4: Approval Engine, In-App Notifications, Shifts, Shift Assignments, Holiday Calendars, and Phase 3 Permissions

-- 1. Reusable Approval Engine
CREATE TABLE approval_workflows (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    request_type VARCHAR(50) NOT NULL CHECK (
        request_type IN ('LEAVE_REQUEST', 'REGULARIZATION', 'OUTSIDE_MOVEMENT', 'OVERTIME', 'SHIFT_CHANGE', 'DOCUMENT_REQUEST')
    ),
    name VARCHAR(120) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    auto_approve BOOLEAN NOT NULL DEFAULT FALSE,
    condition_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE approval_steps (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workflow_id UUID NOT NULL REFERENCES approval_workflows(id) ON DELETE CASCADE,
    step_order INT NOT NULL CHECK (step_order >= 1),
    approver_type VARCHAR(40) NOT NULL CHECK (approver_type IN ('DIRECT_MANAGER', 'ROLE', 'SPECIFIC_USER', 'HR_ADMIN')),
    approver_role_code VARCHAR(50),
    approver_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    sla_hours INT NOT NULL DEFAULT 48,
    UNIQUE (workflow_id, step_order)
);

CREATE TABLE approval_instances (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    workflow_id UUID REFERENCES approval_workflows(id) ON DELETE SET NULL,
    request_type VARCHAR(50) NOT NULL,
    entity_id UUID NOT NULL,
    requester_employee_id UUID NOT NULL REFERENCES employees(id) ON DELETE CASCADE,
    requester_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    status VARCHAR(32) NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    current_step_order INT NOT NULL DEFAULT 1,
    current_approver_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    delegated_to_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    workflow_snapshot JSONB NOT NULL,
    reminder_sent_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (request_type, entity_id)
);

CREATE TABLE approval_actions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    instance_id UUID NOT NULL REFERENCES approval_instances(id) ON DELETE CASCADE,
    step_order INT NOT NULL,
    actor_user_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    action VARCHAR(32) NOT NULL CHECK (action IN ('SUBMITTED', 'APPROVED', 'REJECTED', 'DELEGATED', 'CANCELLED', 'AUTO_APPROVED')),
    comment TEXT,
    acted_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_approval_instances_approver ON approval_instances(status, current_approver_user_id);
CREATE INDEX idx_approval_instances_delegated ON approval_instances(status, delegated_to_user_id);
CREATE INDEX idx_approval_instances_requester ON approval_instances(requester_user_id, created_at DESC);
CREATE INDEX idx_approval_actions_instance ON approval_actions(instance_id, acted_at ASC);

-- 2. In-App Notifications
CREATE TABLE notifications (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    title VARCHAR(200) NOT NULL,
    body TEXT NOT NULL,
    category VARCHAR(50) NOT NULL,
    entity_type VARCHAR(50),
    entity_id VARCHAR(128),
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    read_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_notifications_user_unread ON notifications(user_id, is_read, created_at DESC);

-- 3. Shifts & Shift Assignments
CREATE TABLE shifts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    code VARCHAR(32) NOT NULL,
    name VARCHAR(120) NOT NULL,
    shift_type VARCHAR(32) NOT NULL CHECK (shift_type IN ('FIXED', 'FLEXIBLE', 'ROTATIONAL', 'NIGHT')),
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    check_in_window_start TIME NOT NULL,
    check_in_window_end TIME NOT NULL,
    required_net_minutes INT NOT NULL DEFAULT 540 CHECK (required_net_minutes > 0),
    paid_lunch_minutes INT NOT NULL DEFAULT 60 CHECK (paid_lunch_minutes >= 0),
    punch_window_start_offset_min INT NOT NULL DEFAULT -120,
    punch_window_end_offset_min INT NOT NULL DEFAULT 240,
    weekly_off_days VARCHAR(64) NOT NULL DEFAULT 'SATURDAY,SUNDAY',
    is_night_shift BOOLEAN NOT NULL DEFAULT FALSE,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (company_id, code)
);

CREATE TABLE shift_assignments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    shift_id UUID NOT NULL REFERENCES shifts(id) ON DELETE RESTRICT,
    target_type VARCHAR(20) NOT NULL CHECK (target_type IN ('EMPLOYEE', 'DEPARTMENT')),
    employee_id UUID REFERENCES employees(id) ON DELETE CASCADE,
    department_id UUID REFERENCES departments(id) ON DELETE CASCADE,
    effective_from DATE NOT NULL,
    effective_to DATE,
    assigned_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (
        (target_type = 'EMPLOYEE' AND employee_id IS NOT NULL AND department_id IS NULL) OR
        (target_type = 'DEPARTMENT' AND department_id IS NOT NULL AND employee_id IS NULL)
    )
);

CREATE INDEX idx_shift_assignments_emp ON shift_assignments(employee_id, effective_from, effective_to);
CREATE INDEX idx_shift_assignments_dept ON shift_assignments(department_id, effective_from, effective_to);

-- 4. Holiday Calendars & Holidays
CREATE TABLE holiday_calendars (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL REFERENCES company(id) ON DELETE CASCADE,
    branch_id UUID REFERENCES branches(id) ON DELETE CASCADE,
    name VARCHAR(120) NOT NULL,
    year INT NOT NULL,
    state_name VARCHAR(100),
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE holidays (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    calendar_id UUID NOT NULL REFERENCES holiday_calendars(id) ON DELETE CASCADE,
    holiday_date DATE NOT NULL,
    name VARCHAR(150) NOT NULL,
    holiday_type VARCHAR(32) NOT NULL CHECK (holiday_type IN ('NATIONAL', 'STATE', 'BRANCH', 'OPTIONAL')),
    is_optional BOOLEAN NOT NULL DEFAULT FALSE,
    UNIQUE (calendar_id, holiday_date, name)
);

CREATE INDEX idx_holidays_calendar_date ON holidays(calendar_id, holiday_date);

-- 5. Seed Default Flexible Shift & Default Approval Workflows
INSERT INTO shifts (
    id, company_id, code, name, shift_type,
    start_time, end_time, check_in_window_start, check_in_window_end,
    required_net_minutes, paid_lunch_minutes, weekly_off_days, is_night_shift
) VALUES (
    '00000000-0000-0000-0000-000000000301',
    '00000000-0000-0000-0000-000000000001',
    'FLEX-9H',
    'Standard Flexible (09:00-10:30)',
    'FLEXIBLE',
    '09:00:00',
    '18:00:00',
    '09:00:00',
    '10:30:00',
    540,
    60,
    'SATURDAY,SUNDAY',
    FALSE
);

INSERT INTO approval_workflows (id, company_id, request_type, name, is_active, auto_approve) VALUES
    ('00000000-0000-0000-0000-000000000401', '00000000-0000-0000-0000-000000000001', 'LEAVE_REQUEST', 'Default Manager Approval', TRUE, FALSE),
    ('00000000-0000-0000-0000-000000000402', '00000000-0000-0000-0000-000000000001', 'REGULARIZATION', 'Default Manager Approval', TRUE, FALSE),
    ('00000000-0000-0000-0000-000000000403', '00000000-0000-0000-0000-000000000001', 'OUTSIDE_MOVEMENT', 'Default Manager Approval', TRUE, FALSE),
    ('00000000-0000-0000-0000-000000000404', '00000000-0000-0000-0000-000000000001', 'OVERTIME', 'Manager + HR Approval', TRUE, FALSE),
    ('00000000-0000-0000-0000-000000000405', '00000000-0000-0000-0000-000000000001', 'SHIFT_CHANGE', 'Manager Approval', TRUE, FALSE),
    ('00000000-0000-0000-0000-000000000406', '00000000-0000-0000-0000-000000000001', 'DOCUMENT_REQUEST', 'HR Approval', TRUE, FALSE);

INSERT INTO approval_steps (workflow_id, step_order, approver_type, approver_role_code) VALUES
    ('00000000-0000-0000-0000-000000000401', 1, 'DIRECT_MANAGER', NULL),
    ('00000000-0000-0000-0000-000000000402', 1, 'DIRECT_MANAGER', NULL),
    ('00000000-0000-0000-0000-000000000403', 1, 'DIRECT_MANAGER', NULL),
    ('00000000-0000-0000-0000-000000000404', 1, 'DIRECT_MANAGER', NULL),
    ('00000000-0000-0000-0000-000000000404', 2, 'HR_ADMIN', 'HR_ADMIN'),
    ('00000000-0000-0000-0000-000000000405', 1, 'DIRECT_MANAGER', NULL),
    ('00000000-0000-0000-0000-000000000406', 1, 'HR_ADMIN', 'HR_ADMIN');

-- 6. Phase 3 Permissions
INSERT INTO permissions (code, module, action, description) VALUES
    ('APPROVAL_READ', 'APPROVAL', 'READ', 'View approval requests and history'),
    ('APPROVAL_ACT', 'APPROVAL', 'ACT', 'Approve, reject, or delegate assigned requests'),
    ('APPROVAL_WORKFLOW_WRITE', 'APPROVAL', 'WRITE', 'Configure approval workflows'),
    ('SHIFT_READ', 'SHIFT', 'READ', 'View shifts and shift assignments'),
    ('SHIFT_WRITE', 'SHIFT', 'WRITE', 'Create and update shift definitions'),
    ('SHIFT_ASSIGN', 'SHIFT', 'ASSIGN', 'Assign shifts to employees or departments'),
    ('HOLIDAY_READ', 'HOLIDAY', 'READ', 'View holiday calendars'),
    ('HOLIDAY_WRITE', 'HOLIDAY', 'WRITE', 'Manage holiday calendars and holidays');

-- Assign Phase 3 permissions to roles
INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id, 'COMPANY'
FROM roles r, permissions p
WHERE r.code = 'SUPER_ADMIN'
  AND p.code IN ('APPROVAL_WORKFLOW_WRITE', 'SHIFT_READ', 'HOLIDAY_READ');

INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id, 'COMPANY'
FROM roles r, permissions p
WHERE r.code = 'HR_ADMIN'
  AND p.code IN (
    'APPROVAL_READ', 'APPROVAL_ACT', 'APPROVAL_WORKFLOW_WRITE',
    'SHIFT_READ', 'SHIFT_WRITE', 'SHIFT_ASSIGN',
    'HOLIDAY_READ', 'HOLIDAY_WRITE'
  );

INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id, 'COMPANY'
FROM roles r, permissions p
WHERE r.code = 'HR_EXECUTIVE'
  AND p.code IN ('SHIFT_READ', 'SHIFT_ASSIGN', 'HOLIDAY_READ');

INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id,
       CASE WHEN p.code IN ('SHIFT_READ', 'HOLIDAY_READ') THEN 'COMPANY' ELSE 'DEPT' END
FROM roles r, permissions p
WHERE r.code = 'DEPT_MANAGER'
  AND p.code IN ('APPROVAL_READ', 'APPROVAL_ACT', 'SHIFT_READ', 'SHIFT_ASSIGN', 'HOLIDAY_READ');

INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id,
       CASE WHEN p.code IN ('SHIFT_READ', 'HOLIDAY_READ') THEN 'COMPANY' ELSE 'TEAM' END
FROM roles r, permissions p
WHERE r.code = 'TEAM_LEADER'
  AND p.code IN ('APPROVAL_READ', 'APPROVAL_ACT', 'SHIFT_READ', 'HOLIDAY_READ');

INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id,
       CASE WHEN p.code = 'APPROVAL_READ' THEN 'SELF' ELSE 'COMPANY' END
FROM roles r, permissions p
WHERE r.code IN ('EMPLOYEE', 'PAYROLL_ADMIN')
  AND p.code IN ('APPROVAL_READ', 'SHIFT_READ', 'HOLIDAY_READ');

