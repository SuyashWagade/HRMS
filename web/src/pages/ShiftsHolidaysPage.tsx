import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiFetch, type ApiError } from '../api/client';
import { useAuth } from '../auth/AuthContext';

interface Shift {
  id: string;
  code: string;
  name: string;
  shiftType: string;
  startTime: string;
  endTime: string;
  checkInWindowStart: string;
  checkInWindowEnd: string;
  requiredNetMinutes: number;
  paidLunchMinutes: number;
  weeklyOffDays: string;
}

interface HolidayCalendar {
  id: string;
  name: string;
  year: number;
  stateName: string | null;
  isDefault: boolean;
}

export function ShiftsHolidaysPage() {
  const { can } = useAuth();
  const qc = useQueryClient();
  const year = new Date().getFullYear();

  const [code, setCode] = useState('');
  const [name, setName] = useState('');
  const [warnings, setWarnings] = useState<string[]>([]);
  const [err, setErr] = useState<string | null>(null);

  const shiftsQuery = useQuery({
    queryKey: ['shifts'],
    queryFn: () => apiFetch<Shift[]>('/api/v1/shifts'),
  });

  const calendarsQuery = useQuery({
    queryKey: ['holiday-calendars', year],
    queryFn: () => apiFetch<HolidayCalendar[]>(`/api/v1/holidays/calendars?year=${year}`),
  });

  const createShiftMutation = useMutation({
    mutationFn: () =>
      apiFetch<{ shift: Shift; complianceWarnings: string[] }>('/api/v1/shifts', {
        method: 'POST',
        body: JSON.stringify({
          code,
          name,
          shiftType: 'FLEXIBLE',
          startTime: '09:00:00',
          endTime: '18:00:00',
          checkInWindowStart: '09:00:00',
          checkInWindowEnd: '10:30:00',
          requiredNetMinutes: 540,
          paidLunchMinutes: 60,
          weeklyOffDays: 'SATURDAY,SUNDAY',
        }),
      }),
    onSuccess: (res) => {
      setErr(null);
      setWarnings(res.complianceWarnings);
      setCode('');
      setName('');
      qc.invalidateQueries({ queryKey: ['shifts'] });
    },
    onError: (e: ApiError) => setErr(e.detail || 'Failed to create shift'),
  });

  return (
    <div>
      <h2 style={{ marginTop: 0 }}>Shifts & Holidays</h2>

      {warnings.length > 0 && (
        <div className="card" style={{ borderColor: '#f59e0b' }}>
          <strong>Compliance Warnings:</strong>
          <ul>
            {warnings.map((w, i) => <li key={i}>{w}</li>)}
          </ul>
        </div>
      )}

      <div className="card">
        <h3 style={{ marginTop: 0 }}>Active Shifts</h3>
        {can('SHIFT_WRITE') && (
          <div style={{ display: 'flex', gap: '0.5rem', marginBottom: '1rem' }}>
            <input placeholder="Shift Code (e.g. NIGHT-1)" value={code} onChange={(e) => setCode(e.target.value)} />
            <input placeholder="Shift Name" value={name} onChange={(e) => setName(e.target.value)} />
            <button className="btn" onClick={() => createShiftMutation.mutate()} disabled={!code || !name}>
              Add Shift
            </button>
          </div>
        )}
        {err && <p className="error-text">{err}</p>}
        <table>
          <thead>
            <tr>
              <th>Code</th>
              <th>Name</th>
              <th>Type</th>
              <th>Window</th>
              <th>Net / Lunch (min)</th>
              <th>Weekly Off</th>
            </tr>
          </thead>
          <tbody>
            {shiftsQuery.data?.map((s) => (
              <tr key={s.id}>
                <td><code>{s.code}</code></td>
                <td>{s.name}</td>
                <td><span className="badge">{s.shiftType}</span></td>
                <td>{s.checkInWindowStart} – {s.checkInWindowEnd}</td>
                <td>{s.requiredNetMinutes} / {s.paidLunchMinutes}</td>
                <td>{s.weeklyOffDays}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <div className="card">
        <h3 style={{ marginTop: 0 }}>Holiday Calendars ({year})</h3>
        {calendarsQuery.data?.length === 0 && <p style={{ color: 'var(--muted)' }}>No holiday calendars for {year}.</p>}
        {calendarsQuery.data && calendarsQuery.data.length > 0 && (
          <table>
            <thead>
              <tr>
                <th>Name</th>
                <th>State</th>
                <th>Year</th>
                <th>Default</th>
              </tr>
            </thead>
            <tbody>
              {calendarsQuery.data.map((c) => (
                <tr key={c.id}>
                  <td>{c.name}</td>
                  <td>{c.stateName ?? 'All'}</td>
                  <td>{c.year}</td>
                  <td>{c.isDefault ? 'Yes' : 'No'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </div>
  );
}

