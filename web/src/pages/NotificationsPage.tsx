import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiFetch } from '../api/client';

interface NotificationItem {
  id: string;
  title: string;
  body: string;
  category: string;
  isRead: boolean;
  createdAt: string;
}

interface PageResponse<T> {
  items: T[];
}

export function NotificationsPage() {
  const qc = useQueryClient();

  const notifQuery = useQuery({
    queryKey: ['notifications'],
    queryFn: () => apiFetch<PageResponse<NotificationItem>>('/api/v1/notifications?size=50'),
  });

  const markReadMutation = useMutation({
    mutationFn: (id: string) => apiFetch(`/api/v1/notifications/${id}/read`, { method: 'POST' }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['notifications'] });
      qc.invalidateQueries({ queryKey: ['notifications-unread'] });
    },
  });

  const markAllMutation = useMutation({
    mutationFn: () => apiFetch('/api/v1/notifications/read-all', { method: 'POST' }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['notifications'] });
      qc.invalidateQueries({ queryKey: ['notifications-unread'] });
    },
  });

  return (
    <div>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '1rem' }}>
        <h2 style={{ margin: 0 }}>Notifications</h2>
        <button className="btn btn-secondary" onClick={() => markAllMutation.mutate()}>
          Mark All Read
        </button>
      </div>

      <div className="card">
        {notifQuery.data?.items.length === 0 && <p style={{ color: 'var(--muted)' }}>No notifications yet.</p>}
        {notifQuery.data?.items.map((n) => (
          <div
            key={n.id}
            style={{
              padding: '0.75rem 0',
              borderBottom: '1px solid var(--border)',
              display: 'flex',
              justifyContent: 'space-between',
              alignItems: 'center',
              opacity: n.isRead ? 0.65 : 1,
            }}
          >
            <div>
              <strong>{n.title}</strong> <span className="badge">{n.category}</span>
              <div style={{ fontSize: '0.9rem', marginTop: '0.25rem' }}>{n.body}</div>
            </div>
            {!n.isRead && (
              <button className="btn btn-secondary" onClick={() => markReadMutation.mutate(n.id)}>
                Mark Read
              </button>
            )}
          </div>
        ))}
      </div>
    </div>
  );
}

