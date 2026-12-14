import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { apiFetch, type ApiError } from '../api/client';

interface AuditLog {
  id: number;
  eventId: string;
  occurredAt: string;
  actorEmail: string | null;
  action: string;
  module: string;
  entityType: string;
  entityId: string;
  ipAddress: string | null;
}

interface PageResponse<T> {
  items: T[];
  totalItems: number;
}

export function AuditLogsPage() {
  const [chainStatus, setChainStatus] = useState<string | null>(null);

  const logsQuery = useQuery({
    queryKey: ['audit-logs'],
    queryFn: () => apiFetch<PageResponse<AuditLog>>('/api/v1/audit-logs?size=50'),
  });

  const verifyChain = async () => {
    setChainStatus('Verifying...');
    try {
      const res = await apiFetch<{ valid: boolean }>('/api/v1/audit-logs/verify-chain');
      setChainStatus(res.valid ? 'Chain intact (SHA-256 verified)' : 'CHAIN TAMPERING DETECTED');
    } catch (e) {
      setChainStatus((e as ApiError).detail || 'Verification failed');
    }
  };

  return (
    <div>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '1rem' }}>
        <h2 style={{ margin: 0 }}>Audit Logs</h2>
        <div style={{ display: 'flex', alignItems: 'center', gap: '0.75rem' }}>
          {chainStatus && <span className="badge">{chainStatus}</span>}
          <button className="btn btn-secondary" onClick={verifyChain}>Verify Hash Chain</button>
        </div>
      </div>

      <div className="card">
        {logsQuery.isLoading && <p>Loading audit logs...</p>}
        {logsQuery.isError && (
          <p className="error-text">{(logsQuery.error as unknown as ApiError)?.detail || 'Failed to load audit logs'}</p>
        )}
        {logsQuery.data && (
          <table>
            <thead>
              <tr>
                <th>Time (UTC)</th>
                <th>Actor</th>
                <th>Action</th>
                <th>Module</th>
                <th>Entity</th>
                <th>IP</th>
              </tr>
            </thead>
            <tbody>
              {logsQuery.data.items.map((log) => (
                <tr key={log.id}>
                  <td>{new Date(log.occurredAt).toISOString()}</td>
                  <td>{log.actorEmail ?? 'SYSTEM'}</td>
                  <td><code>{log.action}</code></td>
                  <td>{log.module}</td>
                  <td>{log.entityType}:{log.entityId.slice(0, 8)}</td>
                  <td>{log.ipAddress ?? '-'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </div>
  );
}

