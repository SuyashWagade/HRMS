import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiFetch, type ApiError } from '../api/client';
import { useAuth } from '../auth/AuthContext';

interface LeaveType {
  id: string;
  code: string;
  name: string;
  isPaid: boolean;
}

interface LeavePolicy {
  id: string;
  leaveTypeId: string;
  annualAllocation: number;
  monthlyAccrual: number;
  maxCarryForward: number;
  allowDuringProbation: boolean;
  sandwichRuleEnabled: boolean;
}

export function LeavePage() {
  const { can } = useAuth();
  const qc = useQueryClient();
  const now = new Date();
  const leaveYear = now.getMonth() + 1 >= 4 ? now.getFullYear() : now.getFullYear() - 1;

  const typesQuery = useQuery({
    queryKey: ['leave-types'],
    queryFn: () => apiFetch<LeaveType[]>('/api/v1/leave/types'),
  });

  const policiesQuery = useQuery({
    queryKey: ['leave-policies'],
    queryFn: () => apiFetch<LeavePolicy[]>('/api/v1/leave/policies'),
  });

  const accrualMutation = useMutation({
    mutationFn: () => apiFetch<{ processed: number }>(`/api/v1/leave/accruals/run?leaveYear=${leaveYear}`, { method: 'POST' }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['leave-policies'] }),
  });

  const typeMap = Object.fromEntries((typesQuery.data ?? []).map((t) => [t.id, t]));

  return (
    <div>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '1rem' }}>
        <h2 style={{ margin: 0 }}>Leave Management (FY {leaveYear}–{leaveYear + 1})</h2>
        {can('LEAVE_ADJUST') && (
          <button className="btn" onClick={() => accrualMutation.mutate()} disabled={accrualMutation.isPending}>
            {accrualMutation.isPending ? 'Running...' : 'Run Monthly Accrual'}
          </button>
        )}
      </div>

      {accrualMutation.isSuccess && (
        <div className="card">Monthly accrual processed for {accrualMutation.data.processed} employee-policy pairs.</div>
      )}
      {accrualMutation.isError && (
        <div className="card error-text">{(accrualMutation.error as unknown as ApiError)?.detail}</div>
      )}

      <div className="card">
        <h3 style={{ marginTop: 0 }}>Active Leave Policies</h3>
        <table>
          <thead>
            <tr>
              <th>Type</th>
              <th>Annual</th>
              <th>Monthly Accrual</th>
              <th>Max Carry Forward</th>
              <th>Probation Allowed</th>
              <th>Sandwich Rule</th>
            </tr>
          </thead>
          <tbody>
            {policiesQuery.data?.map((p) => {
              const t = typeMap[p.leaveTypeId];
              return (
                <tr key={p.id}>
                  <td><code>{t?.code ?? p.leaveTypeId}</code> — {t?.name}</td>
                  <td>{p.annualAllocation}</td>
                  <td>{p.monthlyAccrual}</td>
                  <td>{p.maxCarryForward}</td>
                  <td>{p.allowDuringProbation ? 'Yes' : 'No'}</td>
                  <td>{p.sandwichRuleEnabled ? 'ON' : 'OFF'}</td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
    </div>
  );
}

