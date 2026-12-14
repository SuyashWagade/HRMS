import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiFetch, type ApiError } from '../api/client';
import { useAuth } from '../auth/AuthContext';

interface ApprovalInstance {
  id: string;
  requestType: string;
  entityId: string;
  status: string;
  currentStepOrder: number;
  createdAt: string;
}

interface PageResponse<T> {
  items: T[];
}

export function ApprovalsPage() {
  const { can } = useAuth();
  const qc = useQueryClient();
  const [rejectId, setRejectId] = useState<string | null>(null);
  const [rejectComment, setRejectComment] = useState('');
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const pendingQuery = useQuery({
    queryKey: ['approvals-pending'],
    queryFn: () => apiFetch<PageResponse<ApprovalInstance>>('/api/v1/approvals/pending'),
    enabled: can('APPROVAL_ACT'),
  });

  const mineQuery = useQuery({
    queryKey: ['approvals-mine'],
    queryFn: () => apiFetch<PageResponse<ApprovalInstance>>('/api/v1/approvals/mine'),
  });

  const actMutation = useMutation({
    mutationFn: ({ id, action, comment }: { id: string; action: string; comment?: string }) =>
      apiFetch(`/api/v1/approvals/${id}/act`, {
        method: 'POST',
        body: JSON.stringify({ action, comment }),
      }),
    onSuccess: () => {
      setErrorMsg(null);
      setRejectId(null);
      setRejectComment('');
      qc.invalidateQueries({ queryKey: ['approvals-pending'] });
      qc.invalidateQueries({ queryKey: ['approvals-mine'] });
    },
    onError: (err: ApiError) => setErrorMsg(err.detail || 'Action failed'),
  });

  return (
    <div>
      <h2 style={{ marginTop: 0 }}>Approvals</h2>
      {errorMsg && <div className="card error-text">{errorMsg}</div>}

      {can('APPROVAL_ACT') && (
        <div className="card">
          <h3 style={{ marginTop: 0 }}>Pending My Action</h3>
          {pendingQuery.isLoading && <p>Loading pending approvals...</p>}
          {pendingQuery.data?.items.length === 0 && <p style={{ color: 'var(--muted)' }}>No pending approvals.</p>}
          {pendingQuery.data && pendingQuery.data.items.length > 0 && (
            <table>
              <thead>
                <tr>
                  <th>Type</th>
                  <th>Step</th>
                  <th>Submitted (UTC)</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {pendingQuery.data.items.map((item) => (
                  <tr key={item.id}>
                    <td><span className="badge">{item.requestType}</span></td>
                    <td>Step {item.currentStepOrder}</td>
                    <td>{new Date(item.createdAt).toISOString()}</td>
                    <td style={{ display: 'flex', gap: '0.5rem' }}>
                      <button
                        className="btn"
                        onClick={() => actMutation.mutate({ id: item.id, action: 'APPROVED' })}
                      >
                        Approve
                      </button>
                      <button
                        className="btn btn-secondary"
                        onClick={() => { setRejectId(item.id); setRejectComment(''); }}
                      >
                        Reject
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>
      )}

      <div className="card">
        <h3 style={{ marginTop: 0 }}>My Submitted Requests</h3>
        {mineQuery.isLoading && <p>Loading...</p>}
        {mineQuery.data?.items.length === 0 && <p style={{ color: 'var(--muted)' }}>No submitted requests.</p>}
        {mineQuery.data && mineQuery.data.items.length > 0 && (
          <table>
            <thead>
              <tr>
                <th>Type</th>
                <th>Status</th>
                <th>Step</th>
                <th>Submitted (UTC)</th>
              </tr>
            </thead>
            <tbody>
              {mineQuery.data.items.map((item) => (
                <tr key={item.id}>
                  <td>{item.requestType}</td>
                  <td><span className="badge">{item.status}</span></td>
                  <td>{item.currentStepOrder}</td>
                  <td>{new Date(item.createdAt).toISOString()}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>

      {rejectId && (
        <div className="modal-backdrop">
          <div className="modal-card">
            <h3 style={{ marginTop: 0 }}>Reject Request</h3>
            <label>Rejection Comment (required)</label>
            <input value={rejectComment} onChange={(e) => setRejectComment(e.target.value)} />
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem', marginTop: '1rem' }}>
              <button className="btn btn-secondary" onClick={() => setRejectId(null)}>Cancel</button>
              <button
                className="btn"
                onClick={() => actMutation.mutate({ id: rejectId, action: 'REJECTED', comment: rejectComment })}
              >
                Confirm Reject
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

