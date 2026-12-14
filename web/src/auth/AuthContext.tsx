import React, { createContext, useContext, useEffect, useState } from 'react';
import { apiFetch, getRefreshToken, setAccessToken, setRefreshToken } from '../api/client';

export interface UserSummary {
  userId: string;
  email: string;
  employeeId: string | null;
  roles: string[];
  permissions: Record<string, string>;
}

interface AuthContextValue {
  user: UserSummary | null;
  loading: boolean;
  login: (email: string, password: string) => Promise<void>;
  logout: () => Promise<void>;
  can: (permission: string) => boolean;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [user, setUser] = useState<UserSummary | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    const rt = getRefreshToken();
    if (!rt) {
      setLoading(false);
      return;
    }
    apiFetch<{ accessToken: string; refreshToken: string; user: UserSummary }>('/api/v1/auth/refresh', {
      method: 'POST',
      body: JSON.stringify({ refreshToken: rt }),
    })
      .then((res) => {
        setAccessToken(res.accessToken);
        setRefreshToken(res.refreshToken);
        setUser(res.user);
      })
      .catch(() => {
        setAccessToken(null);
        setRefreshToken(null);
      })
      .finally(() => setLoading(false));
  }, []);

  const login = async (email: string, password: string) => {
    const res = await apiFetch<{ accessToken: string; refreshToken: string; user: UserSummary }>(
      '/api/v1/auth/login',
      {
        method: 'POST',
        body: JSON.stringify({ email, password }),
      }
    );
    setAccessToken(res.accessToken);
    setRefreshToken(res.refreshToken);
    setUser(res.user);
  };

  const logout = async () => {
    const rt = getRefreshToken();
    if (rt) {
      await apiFetch('/api/v1/auth/logout', {
        method: 'POST',
        body: JSON.stringify({ refreshToken: rt }),
      }).catch(() => {});
    }
    setAccessToken(null);
    setRefreshToken(null);
    setUser(null);
  };

  const can = (permission: string) => Boolean(user?.permissions?.[permission]);

  return (
    <AuthContext.Provider value={{ user, loading, login, logout, can }}>
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider');
  return ctx;
}

