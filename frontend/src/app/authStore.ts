import { create } from 'zustand';
import type { TokenResponse, UserDto } from '@/shared/types/api';

export const AUTH_STORAGE_KEY = 'smartstock_auth';

interface PersistedAuthPayload {
  accessToken: string;
  refreshToken: string;
  user: UserDto;
}

export interface AuthState {
  user: UserDto | null;
  accessToken: string | null;
  refreshToken: string | null;
  isAuthenticated: boolean;
  isAdmin: boolean;
  setSession: (payload: Pick<TokenResponse, 'accessToken' | 'refreshToken' | 'user'>) => void;
  updateUser: (user: UserDto) => void;
  clearSession: () => void;
}

function getSafeStorage(): Storage | null {
  try {
    if (typeof window !== 'undefined' && window.localStorage) {
      return window.localStorage;
    }
  } catch {
    // Ignore storage access errors in restricted browser contexts.
  }
  return null;
}

function isValidPersistedAuth(value: unknown): value is PersistedAuthPayload {
  if (!value || typeof value !== 'object') {
    return false;
  }
  const candidate = value as Record<string, unknown>;
  const user = candidate.user as Record<string, unknown> | undefined;
  return (
    typeof candidate.accessToken === 'string' &&
    candidate.accessToken.length > 0 &&
    typeof candidate.refreshToken === 'string' &&
    candidate.refreshToken.length > 0 &&
    Boolean(user) &&
    typeof user?.id === 'number' &&
    typeof user?.username === 'string' &&
    (user?.role === 'ADMIN' || user?.role === 'STAFF')
  );
}

function readPersistedAuth(): Partial<PersistedAuthPayload> {
  const storage = getSafeStorage();
  if (!storage) {
    return {};
  }
  try {
    const raw = storage.getItem(AUTH_STORAGE_KEY);
    if (!raw) {
      return {};
    }
    const parsed: unknown = JSON.parse(raw);
    if (!isValidPersistedAuth(parsed)) {
      storage.removeItem(AUTH_STORAGE_KEY);
      return {};
    }
    return parsed;
  } catch {
    storage.removeItem(AUTH_STORAGE_KEY);
    return {};
  }
}

function writePersistedAuth(payload: PersistedAuthPayload): void {
  const storage = getSafeStorage();
  if (!storage) {
    return;
  }
  try {
    storage.setItem(AUTH_STORAGE_KEY, JSON.stringify(payload));
  } catch {
    // Ignore quota/storage write failures cleanly.
  }
}

function removePersistedAuth(): void {
  const storage = getSafeStorage();
  if (!storage) {
    return;
  }
  try {
    storage.removeItem(AUTH_STORAGE_KEY);
  } catch {
    // Ignore storage removal failures cleanly.
  }
}

const initial = readPersistedAuth();

export const useAuthStore = create<AuthState>((set, get) => ({
  user: initial.user ?? null,
  accessToken: initial.accessToken ?? null,
  refreshToken: initial.refreshToken ?? null,
  isAuthenticated: Boolean(initial.accessToken && initial.user),
  isAdmin: initial.user?.role === 'ADMIN',

  setSession: ({ accessToken, refreshToken, user }) => {
    writePersistedAuth({ accessToken, refreshToken, user });
    set({
      user,
      accessToken,
      refreshToken,
      isAuthenticated: true,
      isAdmin: user.role === 'ADMIN',
    });
  },

  updateUser: (user) => {
    const { accessToken, refreshToken } = get();
    if (accessToken && refreshToken) {
      writePersistedAuth({ accessToken, refreshToken, user });
    }
    set({
      user,
      isAuthenticated: Boolean(accessToken && user),
      isAdmin: user.role === 'ADMIN',
    });
  },

  clearSession: () => {
    removePersistedAuth();
    set({
      user: null,
      accessToken: null,
      refreshToken: null,
      isAuthenticated: false,
      isAdmin: false,
    });
  },
}));
