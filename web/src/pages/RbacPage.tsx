import { useQuery } from '@tanstack/react-query';
import { apiFetch, type ApiError } from '../api/client';

interface RolePermission {
  permissionCode: string;
  module: string;
  action: string;
  description: string;
  scope: string;
}

interface RoleMatrix {
  id: string;
  code: string;
  name: string;
  description: string | null;
  permissions: RolePermission[];
}

export function RbacPage() {
  const rolesQuery = useQuery({
    queryKey: ['rbac-roles'],
    queryFn: () => apiFetch<RoleMatrix[]>('/api/v1/rbac/roles'),
  });

  return (
    <div>
      <h2 style={{ marginTop: 0 }}>Roles & Permissions Matrix</h2>
      {rolesQuery.isLoading && <div className="card">Loading roles...</div>}
      {rolesQuery.isError && (
        <div className="card error-text">{(rolesQuery.error as unknown as ApiError)?.detail || 'Failed to load RBAC matrix'}</div>
      )}
      {rolesQuery.data?.map((role) => (
        <div key={role.id} className="card">
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
            <div>
              <h3 style={{ margin: '0 0 0.25rem 0' }}>{role.name}</h3>
              <span style={{ color: 'var(--muted)', fontSize: '0.85rem' }}>{role.code} — {role.description}</span>
            </div>
            <span className="badge">{role.permissions.length} permissions</span>
          </div>
          <table style={{ marginTop: '0.75rem' }}>
            <thead>
              <tr>
                <th>Permission</th>
                <th>Module</th>
                <th>Scope</th>
                <th>Description</th>
              </tr>
            </thead>
            <tbody>
              {role.permissions.map((p) => (
                <tr key={p.permissionCode}>
                  <td><code>{p.permissionCode}</code></td>
                  <td>{p.module}</td>
                  <td><span className="badge">{p.scope}</span></td>
                  <td>{p.description}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ))}
    </div>
  );
}

