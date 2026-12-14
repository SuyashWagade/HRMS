import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { apiFetch, type ApiError } from '../api/client';

interface AttendanceDaily {
  id: string;
  employeeId: string;
  businessDate: string;
  status: string;
  flags: string[];
  netWorkedMinutes: number;
  deductibleBreakMinutes: number;
  expectedExitTime: string | null;
}

export function AttendancePage() {
  const [date, setDate] = useState(new Date().toISOString().slice(0, 10));

  const query = useQuery({
    queryKey: ['web-att-team', date],
    queryFn: () => apiFetch<AttendanceDaily[]>(`/api/v1/attendance/team?date=${date}`),
  });

  return (
    <div>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '1rem' }}>
        <h2 style={{ margin: 0 }}>Attendance</h2>
        <div style={{ width: 180 }}>
          <input type="date" value={date} onChange={(e) => setDate(e.target.value)} />
        </div>
      </div>

      <div className="card">
        {query.isLoading && <p>Loading attendance...</p>}
        {query.isError && <p className="error-text">{(query.error as unknown as ApiError)?.detail}</p>}
        {query.data?.length === 0 && <p style={{ color: 'var(--muted)' }}>No attendance records for {date}.</p>}
        {query.data && query.data.length > 0 && (
          <table>
            <thead>
              <tr>
                <th>Employee ID</th>
                <th>Status</th>
                <th>Flags</th>
                <th>Net Worked</th>
                <th>Deductible Breaks</th>
                <th>Expected Exit</th>
              </tr>
            </thead>
            <tbody>
              {query.data.map((d) => (
                <tr key={d.id}>
                  <td><code>{d.employeeId.slice(0, 8)}</code></td>
                  <td><span className="badge">{d.status}</span></td>
                  <td>{d.flags.length > 0 ? d.flags.join(', ') : '-'}</td>
                  <td>{Math.floor(d.netWorkedMinutes / 60)}h {d.netWorkedMinutes % 60}m</td>
                  <td>{d.deductibleBreakMinutes}m</td>
                  <td>{d.expectedExitTime ? new Date(d.expectedExitTime).toLocaleTimeString() : '-'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </div>
  );
}

