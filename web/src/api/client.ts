export interface ApiError {
  status: number;
  title: string;
  detail: string;
  code?: string;
}

const API_BASE = import.meta.env.VITE_API_BASE_URL ?? '';

let accessTokenMemory: string | null = null;
let refreshPromise: Promise<string | null> | null = null;

export function setAccessToken(token: string | null) {
  accessTokenMemory = token;
}

export function getRefreshToken(): string | null {
  return sessionStorage.getItem('hrms_refresh_token');
}

export function setRefreshToken(token: string | null) {
  if (token) {
    sessionStorage.setItem('hrms_refresh_token', token);
  } else {
    sessionStorage.removeItem('hrms_refresh_token');
  }
}

async function tryRefresh(): Promise<string | null> {
  if (refreshPromise) return refreshPromise;
  const rt = getRefreshToken();
  if (!rt) return null;

  refreshPromise = (async () => {
    try {
      const res = await fetch(`${API_BASE}/api/v1/auth/refresh`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ refreshToken: rt }),
      });
      if (!res.ok) {
        setAccessToken(null);
        setRefreshToken(null);
        return null;
      }
      const data = await res.json();
      setAccessToken(data.accessToken);
      setRefreshToken(data.refreshToken);
      return data.accessToken as string;
    } finally {
      refreshPromise = null;
    }
  })();

  return refreshPromise;
}

export async function apiFetch<T>(path: string, init: RequestInit = {}): Promise<T> {
  const headers = new Headers(init.headers);
  if (!headers.has('Content-Type') && init.body) {
    headers.set('Content-Type', 'application/json');
  }
  if (accessTokenMemory) {
    headers.set('Authorization', `Bearer ${accessTokenMemory}`);
  }

  let res = await fetch(`${API_BASE}${path}`, { ...init, headers });

  if (res.status === 401 && !path.startsWith('/api/v1/auth/')) {
    const newToken = await tryRefresh();
    if (newToken) {
      headers.set('Authorization', `Bearer ${newToken}`);
      res = await fetch(`${API_BASE}${path}`, { ...init, headers });
    }
  }

  if (!res.ok) {
    let err: ApiError = {
      status: res.status,
      title: res.statusText,
      detail: 'Request failed',
    };
    try {
      const pd = await res.json();
      err = {
        status: res.status,
        title: pd.title ?? res.statusText,
        detail: pd.detail ?? 'Request failed',
        code: pd.code,
      };
    } catch {
      // ignore non-json error body
    }
    throw err;
  }

  if (res.status === 204) {
    return undefined as T;
  }
  return res.json() as Promise<T>;
}

export async function apiFetchBlob(path: string): Promise<Blob> {
  const headers = new Headers();
  if (accessTokenMemory) {
    headers.set('Authorization', `Bearer ${accessTokenMemory}`);
  }
  let res = await fetch(`${API_BASE}${path}`, { headers });
  if (res.status === 401) {
    const newToken = await tryRefresh();
    if (newToken) {
      headers.set('Authorization', `Bearer ${newToken}`);
      res = await fetch(`${API_BASE}${path}`, { headers });
    }
  }
  if (!res.ok) {
    throw { status: res.status, title: res.statusText, detail: 'Download failed' } as ApiError;
  }
  return res.blob();
}

