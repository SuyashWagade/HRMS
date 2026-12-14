import { create } from 'zustand';
import * as Keychain from 'react-native-keychain';

export interface MobileUser {
  userId: string;
  email: string;
  employeeId: string | null;
  roles: string[];
  permissions: Record<string, string>;
}

interface AuthState {
  accessToken: string | null;
  user: MobileUser | null;
  hydrated: boolean;
  setSession: (accessToken: string, refreshToken: string, user: MobileUser) => Promise<void>;
  getStoredRefreshToken: () => Promise<string | null>;
  clearSession: () => Promise<void>;
  markHydrated: () => void;
}

const KEYCHAIN_SERVICE = 'com.company.hrms.refresh';

export const useAuthStore = create<AuthState>((set) => ({
  accessToken: null,
  user: null,
  hydrated: false,

  setSession: async (accessToken, refreshToken, user) => {
    await Keychain.setGenericPassword('refresh_token', refreshToken, {
      service: KEYCHAIN_SERVICE,
      accessible: Keychain.ACCESSIBLE.WHEN_UNLOCKED_THIS_DEVICE_ONLY,
    });
    set({ accessToken, user, hydrated: true });
  },

  getStoredRefreshToken: async () => {
    const creds = await Keychain.getGenericPassword({ service: KEYCHAIN_SERVICE });
    return creds ? creds.password : null;
  },

  clearSession: async () => {
    await Keychain.resetGenericPassword({ service: KEYCHAIN_SERVICE });
    set({ accessToken: null, user: null, hydrated: true });
  },

  markHydrated: () => set({ hydrated: true }),
}));

