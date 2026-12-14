import { useState } from 'react';
import { BrowserRouter, NavLink, Navigate, Route, Routes } from 'react-router-dom';
import { QueryClient, QueryClientProvider, useQuery } from '@tanstack/react-query';
import { AuthProvider, useAuth } from './auth/AuthContext';
import { apiFetch } from './api/client';
import { LoginPage } from './pages/LoginPage';
import { EmployeesPage } from './pages/EmployeesPage';
import { RbacPage } from './pages/RbacPage';
import { AuditLogsPage } from './pages/AuditLogsPage';
import { ApprovalsPage } from './pages/ApprovalsPage';
import { ShiftsHolidaysPage } from './pages/ShiftsHolidaysPage';
import { NotificationsPage } from './pages/NotificationsPage';
import { AttendancePage } from './pages/AttendancePage';
import { LeavePage } from './pages/LeavePage';
import { DashboardPage } from './pages/DashboardPage';
import { PayrollPage } from './pages/PayrollPage';

const queryClient = new QueryClient();

function ProtectedShell() {
  const { user, loading, logout, can } = useAuth();
  const [dark, setDark] = useState(false);

  const unreadQuery = useQuery({
    queryKey: ['notifications-unread'],
    queryFn: () => apiFetch<{ unreadCount: number }>('/api/v1/notifications/unread-count'),
    enabled: Boolean(user),
    refetchInterval: 30000,
  });

  const toggleTheme = () => {
    const next = !dark;
    setDark(next);
    document.documentElement.setAttribute('data-theme', next ? 'dark' : 'light');
  };

  if (loading) {
    return <div style={{ padding: '2rem' }}>Loading session...</div>;
  }

  if (!user) {
    return <LoginPage />;
  }

  const unread = unreadQuery.data?.unreadCount ?? 0;

  return (
    <div className="layout">
      <aside className="sidebar">
        <h3 style={{ margin: '0 0 0.5rem 0' }}>Enterprise HRMS</h3>
        <div style={{ fontSize: '0.8rem', color: 'var(--muted)', marginBottom: '1rem' }}>
          {user.email}
          <div>{user.roles.join(', ')}</div>
        </div>

        {can('ATTENDANCE_READ') && <NavLink to="/dashboard">Dashboard</NavLink>}
        <NavLink to="/employees">Employees</NavLink>
        {can('ATTENDANCE_READ') && <NavLink to="/attendance">Attendance</NavLink>}
        {can('LEAVE_READ') && <NavLink to="/leave">Leave</NavLink>}
        {can('PAYROLL_READ') && <NavLink to="/payroll">Payroll</NavLink>}
        {can('APPROVAL_READ') && <NavLink to="/approvals">Approvals</NavLink>}
        {can('SHIFT_READ') && <NavLink to="/shifts">Shifts & Holidays</NavLink>}
        <NavLink to="/notifications">
          Notifications {unread > 0 ? `(${unread})` : ''}
        </NavLink>
        {can('RBAC_READ') && <NavLink to="/rbac">Roles & Permissions</NavLink>}
        {can('AUDIT_LOG_READ') && <NavLink to="/audit-logs">Audit Logs</NavLink>}

        <div style={{ marginTop: 'auto', display: 'flex', flexDirection: 'column', gap: '0.5rem' }}>
          <button className="btn btn-secondary" onClick={toggleTheme}>
            {dark ? 'Light Theme' : 'Dark Theme'}
          </button>
          <button className="btn btn-secondary" onClick={logout}>
            Sign Out
          </button>
        </div>
      </aside>

      <main className="main">
        <Routes>
          {can('ATTENDANCE_READ') && <Route path="/dashboard" element={<DashboardPage />} />}
          <Route path="/employees" element={<EmployeesPage />} />
          {can('ATTENDANCE_READ') && <Route path="/attendance" element={<AttendancePage />} />}
          {can('LEAVE_READ') && <Route path="/leave" element={<LeavePage />} />}
          {can('PAYROLL_READ') && <Route path="/payroll" element={<PayrollPage />} />}
          {can('APPROVAL_READ') && <Route path="/approvals" element={<ApprovalsPage />} />}
          {can('SHIFT_READ') && <Route path="/shifts" element={<ShiftsHolidaysPage />} />}
          <Route path="/notifications" element={<NotificationsPage />} />
          {can('RBAC_READ') && <Route path="/rbac" element={<RbacPage />} />}
          {can('AUDIT_LOG_READ') && <Route path="/audit-logs" element={<AuditLogsPage />} />}
          <Route path="*" element={<Navigate to={can('ATTENDANCE_READ') ? '/dashboard' : '/employees'} replace />} />
        </Routes>
      </main>
    </div>
  );
}

export function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <BrowserRouter>
          <ProtectedShell />
        </BrowserRouter>
      </AuthProvider>
    </QueryClientProvider>
  );
}
