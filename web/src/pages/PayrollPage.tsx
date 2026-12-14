import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiFetch, type ApiError } from '../api/client';
import { useAuth } from '../auth/AuthContext';

interface PayrollRun {
  id: string;
  year: number;
  month: number;
  status: string;
  totalGross: number;
  totalDeductions: number;
  totalNet: number;
}

export function PayrollPage() {
  const { can } = useAuth();
  const qc = useQueryClient();
  const now = new Date();
  const [year, setYear] = useState(now.getFullYear());
  const [month, setMonth] = useState(now.getMonth() + 1);
  const [err, setErr] = useState<string | null>(null);

  const runsQuery = useQuery({
    queryKey: ['payroll-runs'],
    queryFn: () => apiFetch<PayrollRun[]>('/api/v1/payroll/runs'),
    enabled: can('PAYROLL_READ'),
  });

  const generateMutation = useMutation({
    mutationFn: () =>
      apiFetch<PayrollRun>('/api/v1/payroll/runs/generate', {
        method: 'POST',
        body: JSON.stringify({ year, month }),
      }),
    onSuccess: () => {
      setErr(null);
      qc.invalidateQueries({ queryKey: ['payroll-runs'] });
    },
    onError: (e: ApiError) => setErr(e.detail || 'Failed to generate run'),
  });

  const transitionMutation = useMutation({
    mutationFn: ({ id, status }: { id: string; status: string }) =>
      apiFetch<PayrollRun>(`/api/v1/payroll/runs/${id}/transition`, {
        method: 'POST',
        body: JSON.stringify({ status }),
      }),
    onSuccess: () => {
      setErr(null);
      qc.invalidateQueries({ queryKey: ['payroll-runs'] });
    },
    onError: (e: ApiError) => setErr(e.detail || 'Transition failed'),
  });

  return (
    <div>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '1rem' }}>
        <h2 style={{ margin: 0 }}>Payroll Runs</h2>
        {can('PAYROLL_WRITE') && (
          <div style={{ display: 'flex', gap: '0.5rem' }}>
            <input type="number" value={year} onChange={(e) => setYear(Number(e.target.value))} style={{ width: 90 }} />
            <input type="number" min={1} max={12} value={month} onChange={(e) => setMonth(Number(e.target.value))} style={{ width: 70 }} />
            <button className="btn" onClick={() => generateMutation.mutate()} disabled={generateMutation.isPending}>
              {generateMutation.isPending ? 'Calculating...' : 'Generate / Recalculate'}
            </button>
          </div>
        )}
      </div>

      {err && <div className="card error-text">{err}</div>}

      <div className="card">
        {runsQuery.data?.length === 0 && <p style={{ color: 'var(--muted)' }}>No payroll runs generated yet.</p>}
        {runsQuery.data && runsQuery.data.length > 0 && (
          <table>
            <thead>
              <tr>
                <th>Period</th>
                <th>Status</th>
                <th>Gross (INR)</th>
                <th>Deductions (INR)</th>
                <th>Net Pay (INR)</th>
                <th>Actions</th>
              </tr>
            </thead>
            <tbody>
              {runsQuery.data.map((r) => (
                <tr key={r.id}>
                  <td>{r.year}-{String(r.month).padStart(2, '0')}</td>
                  <td><span className="badge">{r.status}</span></td>
                  <td>{r.totalGross}</td>
                  <td>{r.totalDeductions}</td>
                  <td><strong>{r.totalNet}</strong></td>
                  <td style={{ display: 'flex', gap: '0.5rem' }}>
                    {r.status === 'DRAFT' && can('PAYROLL_WRITE') && (
                      <button className="btn btn-secondary" onClick={() => transitionMutation.mutate({ id: r.id, status: 'REVIEW' })}>
                        Move to Review
                      </button>
                    )}
                    {r.status === 'REVIEW' && can('PAYROLL_LOCK') && (
                      <button className="btn btn-secondary" onClick={() => transitionMutation.mutate({ id: r.id, status: 'APPROVED' })}>
                        Approve
                      </button>
                    )}
                    {r.status === 'APPROVED' && can('PAYROLL_LOCK') && (
                      <button className="btn" onClick={() => transitionMutation.mutate({ id: r.id, status: 'LOCKED' })}>
                        Lock & Publish Payslips
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </div>
  );
}

