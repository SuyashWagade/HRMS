import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { apiFetch, apiFetchBlob, type ApiError } from '../api/client';

interface DashboardDto {
  date: string;
  totalHeadcount: number;
  activeHeadcount: number;
  attritionCount: number;
  presentCount: number;
  halfDayCount: number;
  absentCount: number;
  leaveCount: number;
  lateCount: number;
  pendingApprovalsForMe: number;
}

export function DashboardPage() {
  const [date, setDate] = useState(new Date().toISOString().slice(0, 10));

  const dashQuery = useQuery({
    queryKey: ['dashboard', date],
    queryFn: () => apiFetch<DashboardDto>(`/api/v1/reports/dashboard?date=${date}`),
  });

  const downloadCsv = async () => {
    const blob = await apiFetchBlob(`/api/v1/reports/attendance/export?date=${date}`);
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `attendance-${date}.csv`;
    a.click();
    URL.revokeObjectURL(url);
  };

  const d = dashQuery.data;

  return (
    <div>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '1rem' }}>
        <h2 style={{ margin: 0 }}>Workforce & Attendance Dashboard</h2>
        <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
          <input type="date" value={date} onChange={(e) => setDate(e.target.value)} style={{ width: 170 }} />
          <button className="btn btn-secondary" onClick={downloadCsv}>Export CSV</button>
        </div>
      </div>

      {dashQuery.isLoading && <div className="card">Loading dashboard...</div>}
      {dashQuery.isError && <div className="card error-text">{(dashQuery.error as unknown as ApiError)?.detail}</div>}

      {d && (
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))', gap: '1rem' }}>
          <div className="card"><div style={{ color: 'var(--muted)' }}>Active Headcount</div><h2>{d.activeHeadcount}</h2></div>
          <div className="card"><div style={{ color: 'var(--muted)' }}>Present</div><h2>{d.presentCount}</h2></div>
          <div className="card"><div style={{ color: 'var(--muted)' }}>On Leave</div><h2>{d.leaveCount}</h2></div>
          <div className="card"><div style={{ color: 'var(--muted)' }}>Late</div><h2>{d.lateCount}</h2></div>
          <div className="card"><div style={{ color: 'var(--muted)' }}>Absent</div><h2>{d.absentCount}</h2></div>
          <div className="card"><div style={{ color: 'var(--muted)' }}>Pending Approvals</div><h2>{d.pendingApprovalsForMe}</h2></div>
          <div className="card"><div style={{ color: 'var(--muted)' }}>Attrition</div><h2>{d.attritionCount}</h2></div>
        </div>
      )}
    </div>
  );
}

