-- V3: Seed Default Company, Initial Branch/Departments/Designations, Roles, and Permissions

INSERT INTO company (id, name, legal_name, country_code, state_name, timezone, working_week, leave_year_start_month)
VALUES (
    '00000000-0000-0000-0000-000000000001',
    'Enterprise HRMS',
    'Enterprise HRMS Private Limited',
    'IN',
    'Maharashtra',
    'Asia/Kolkata',
    'MON_FRI',
    4
);

INSERT INTO branches (id, company_id, code, name, state_name, city, timezone)
VALUES (
    '00000000-0000-0000-0000-000000000010',
    '00000000-0000-0000-0000-000000000001',
    'HQ-MUM',
    'Mumbai Head Office',
    'Maharashtra',
    'Mumbai',
    'Asia/Kolkata'
);

INSERT INTO departments (id, company_id, code, name) VALUES
    ('00000000-0000-0000-0000-000000000101', '00000000-0000-0000-0000-000000000001', 'ENG', 'Engineering'),
    ('00000000-0000-0000-0000-000000000102', '00000000-0000-0000-0000-000000000001', 'HR', 'Human Resources'),
    ('00000000-0000-0000-0000-000000000103', '00000000-0000-0000-0000-000000000001', 'FIN', 'Finance & Payroll');

INSERT INTO designations (id, company_id, code, name, level_rank) VALUES
    ('00000000-0000-0000-0000-000000000201', '00000000-0000-0000-0000-000000000001', 'SWE', 'Software Engineer', 2),
    ('00000000-0000-0000-0000-000000000202', '00000000-0000-0000-0000-000000000001', 'EM', 'Engineering Manager', 4),
    ('00000000-0000-0000-0000-000000000203', '00000000-0000-0000-0000-000000000001', 'HRM', 'HR Manager', 4),
    ('00000000-0000-0000-0000-000000000204', '00000000-0000-0000-0000-000000000001', 'PA', 'Payroll Administrator', 3);

-- Roles (Section 3)
INSERT INTO roles (code, name, description, is_system) VALUES
    ('SUPER_ADMIN', 'Super Admin', 'System configuration, RBAC, and audit oversight', TRUE),
    ('HR_ADMIN', 'HR Admin', 'Full HR operations, policies, employee lifecycle, and approvals', TRUE),
    ('HR_EXECUTIVE', 'HR Executive', 'Day-to-day HR onboarding, employee records, and attendance/leave views', TRUE),
    ('DEPT_MANAGER', 'Department Manager', 'Department-level visibility and approvals', TRUE),
    ('TEAM_LEADER', 'Team Leader', 'Direct-team visibility and approvals', TRUE),
    ('EMPLOYEE', 'Employee', 'Self-service attendance, leave, profile, and payslips', TRUE),
    ('PAYROLL_ADMIN', 'Payroll Administrator', 'Salary structures, payroll runs, statutory compliance, and payslips', TRUE);

-- Permissions
INSERT INTO permissions (code, module, action, description) VALUES
    ('COMPANY_SETTINGS_READ', 'ORGANIZATION', 'READ', 'View company, branches, departments, designations'),
    ('COMPANY_SETTINGS_WRITE', 'ORGANIZATION', 'WRITE', 'Manage company, branches, departments, designations'),
    ('RBAC_READ', 'IDENTITY', 'READ', 'View roles and permissions matrix'),
    ('RBAC_WRITE', 'IDENTITY', 'WRITE', 'Configure roles, permissions, and user role assignments'),
    ('AUDIT_LOG_READ', 'AUDIT', 'READ', 'View tamper-resistant audit logs'),
    ('EMPLOYEE_READ', 'EMPLOYEE', 'READ', 'View employee directory and profiles'),
    ('EMPLOYEE_CREATE', 'EMPLOYEE', 'CREATE', 'Register and onboard employees'),
    ('EMPLOYEE_UPDATE', 'EMPLOYEE', 'UPDATE', 'Update employee profile and employment details'),
    ('EMPLOYEE_STATUS_CHANGE', 'EMPLOYEE', 'STATUS_CHANGE', 'Confirm, place on notice, resign, or terminate employees'),
    ('EMPLOYEE_SENSITIVE_READ', 'EMPLOYEE', 'SENSITIVE_READ', 'View masked bank and statutory IDs'),
    ('EMPLOYEE_SENSITIVE_WRITE', 'EMPLOYEE', 'SENSITIVE_WRITE', 'Update bank and statutory IDs'),
    ('EMPLOYEE_DOCUMENT_READ', 'EMPLOYEE', 'DOCUMENT_READ', 'Download employee documents'),
    ('EMPLOYEE_DOCUMENT_WRITE', 'EMPLOYEE', 'DOCUMENT_WRITE', 'Upload employee documents');

-- Helper mappings for role_permissions
-- SUPER_ADMIN
INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id, 'COMPANY'
FROM roles r, permissions p
WHERE r.code = 'SUPER_ADMIN'
  AND p.code IN (
    'COMPANY_SETTINGS_READ', 'COMPANY_SETTINGS_WRITE',
    'RBAC_READ', 'RBAC_WRITE',
    'AUDIT_LOG_READ',
    'EMPLOYEE_READ'
  );

-- HR_ADMIN
INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id, 'COMPANY'
FROM roles r, permissions p
WHERE r.code = 'HR_ADMIN'
  AND p.code IN (
    'COMPANY_SETTINGS_READ', 'COMPANY_SETTINGS_WRITE',
    'RBAC_READ',
    'AUDIT_LOG_READ',
    'EMPLOYEE_READ', 'EMPLOYEE_CREATE', 'EMPLOYEE_UPDATE', 'EMPLOYEE_STATUS_CHANGE',
    'EMPLOYEE_SENSITIVE_READ', 'EMPLOYEE_SENSITIVE_WRITE',
    'EMPLOYEE_DOCUMENT_READ', 'EMPLOYEE_DOCUMENT_WRITE'
  );

-- HR_EXECUTIVE
INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id, 'COMPANY'
FROM roles r, permissions p
WHERE r.code = 'HR_EXECUTIVE'
  AND p.code IN (
    'COMPANY_SETTINGS_READ',
    'EMPLOYEE_READ', 'EMPLOYEE_CREATE', 'EMPLOYEE_UPDATE',
    'EMPLOYEE_DOCUMENT_READ', 'EMPLOYEE_DOCUMENT_WRITE'
  );

-- DEPT_MANAGER
INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id,
       CASE WHEN p.code = 'COMPANY_SETTINGS_READ' THEN 'COMPANY'
            WHEN p.code = 'EMPLOYEE_SENSITIVE_READ' THEN 'SELF'
            ELSE 'DEPT' END
FROM roles r, permissions p
WHERE r.code = 'DEPT_MANAGER'
  AND p.code IN ('COMPANY_SETTINGS_READ', 'EMPLOYEE_READ', 'EMPLOYEE_DOCUMENT_READ', 'EMPLOYEE_SENSITIVE_READ');

-- TEAM_LEADER
INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id,
       CASE WHEN p.code = 'COMPANY_SETTINGS_READ' THEN 'COMPANY'
            WHEN p.code = 'EMPLOYEE_SENSITIVE_READ' THEN 'SELF'
            ELSE 'TEAM' END
FROM roles r, permissions p
WHERE r.code = 'TEAM_LEADER'
  AND p.code IN ('COMPANY_SETTINGS_READ', 'EMPLOYEE_READ', 'EMPLOYEE_DOCUMENT_READ', 'EMPLOYEE_SENSITIVE_READ');

-- EMPLOYEE
INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id,
       CASE WHEN p.code = 'COMPANY_SETTINGS_READ' THEN 'COMPANY' ELSE 'SELF' END
FROM roles r, permissions p
WHERE r.code = 'EMPLOYEE'
  AND p.code IN (
    'COMPANY_SETTINGS_READ',
    'EMPLOYEE_READ', 'EMPLOYEE_SENSITIVE_READ',
    'EMPLOYEE_DOCUMENT_READ', 'EMPLOYEE_DOCUMENT_WRITE'
  );

-- PAYROLL_ADMIN
INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id, 'COMPANY'
FROM roles r, permissions p
WHERE r.code = 'PAYROLL_ADMIN'
  AND p.code IN (
    'COMPANY_SETTINGS_READ',
    'AUDIT_LOG_READ',
    'EMPLOYEE_READ', 'EMPLOYEE_SENSITIVE_READ', 'EMPLOYEE_SENSITIVE_WRITE'
  );

