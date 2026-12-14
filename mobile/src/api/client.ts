import { useAuthStore, type MobileUser } from '../store/authStore';

// Default works on physical Android devices via `adb reverse tcp:8080 tcp:8080`
let apiBaseUrl = 'http://localhost:8080';

export function getApiBaseUrl(): string {
  return apiBaseUrl;
}

export function setApiBaseUrl(url: string): void {
  apiBaseUrl = url.trim().replace(/\/+$/, '');
}

let refreshPromise: Promise<string | null> | null = null;

async function refreshSession(): Promise<string | null> {
  if (refreshPromise) return refreshPromise;
  refreshPromise = (async () => {
    const store = useAuthStore.getState();
    const rt = await store.getStoredRefreshToken();
    if (!rt) return null;
    try {
      const res = await fetch(`${apiBaseUrl}/api/v1/auth/refresh`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ refreshToken: rt }),
      });
      if (!res.ok) {
        await store.clearSession();
        return null;
      }
      const data = (await res.json()) as {
        accessToken: string;
        refreshToken: string;
        user: MobileUser;
      };
      await store.setSession(data.accessToken, data.refreshToken, data.user);
      return data.accessToken;
    } finally {
      refreshPromise = null;
    }
  })();
  return refreshPromise;
}

export async function mobileApiFetch<T>(path: string, init: RequestInit = {}): Promise<T> {
  const store = useAuthStore.getState();
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    ...(init.headers as Record<string, string> | undefined),
  };
  if (store.accessToken) {
    headers.Authorization = `Bearer ${store.accessToken}`;
  }

  let res = await fetch(`${apiBaseUrl}${path}`, { ...init, headers });
  if (res.status === 401 && !path.startsWith('/api/v1/auth/')) {
    const newToken = await refreshSession();
    if (newToken) {
      headers.Authorization = `Bearer ${newToken}`;
      res = await fetch(`${apiBaseUrl}${path}`, { ...init, headers });
    }
  }

  if (!res.ok) {
    let detail = `Request failed (${res.status})`;
    try {
      const pd = await res.json();
      detail = pd.detail || detail;
    } catch {
      // ignore non-json
    }
    throw new Error(detail);
  }

  if (res.status === 204) return undefined as T;
  return res.json() as Promise<T>;
}

export { refreshSession };
