import { beforeEach, describe, expect, it } from 'vitest';
import { AUTH_STORAGE_KEY, useAuthStore } from '@/app/authStore';
import type { UserDto } from '@/shared/types/api';

const ADMIN_USER: UserDto = {
  id: 1,
  username: 'admin',
  fullName: 'Quản trị viên Kho',
  email: 'admin@smartstock.vn',
  role: 'ADMIN',
  isActive: true,
  lastLoginAt: null,
  createdAt: '2026-12-01T08:00:00Z',
};

const STAFF_USER: UserDto = {
  id: 2,
  username: 'staff',
  fullName: 'Nhân viên Kho',
  email: null,
  role: 'STAFF',
  isActive: true,
  lastLoginAt: null,
  createdAt: '2026-12-01T08:00:00Z',
};

describe('useAuthStore', () => {
  beforeEach(() => {
    window.localStorage.clear();
    useAuthStore.getState().clearSession();
  });

  it('persists session and derives isAuthenticated and isAdmin flags', () => {
    useAuthStore.getState().setSession({
      accessToken: 'acc-1',
      refreshToken: 'ref-1',
      user: ADMIN_USER,
    });

    const state = useAuthStore.getState();
    expect(state.isAuthenticated).toBe(true);
    expect(state.isAdmin).toBe(true);
    expect(state.user?.username).toBe('admin');

    const stored = JSON.parse(window.localStorage.getItem(AUTH_STORAGE_KEY) ?? '{}') as {
      accessToken?: string;
      refreshToken?: string;
      user?: UserDto;
    };
    expect(stored.accessToken).toBe('acc-1');
    expect(stored.refreshToken).toBe('ref-1');
    expect(stored.user?.role).toBe('ADMIN');
  });

  it('updates user info and role flags while preserving tokens', () => {
    useAuthStore.getState().setSession({
      accessToken: 'acc-1',
      refreshToken: 'ref-1',
      user: ADMIN_USER,
    });

    useAuthStore.getState().updateUser(STAFF_USER);
    const state = useAuthStore.getState();
    expect(state.accessToken).toBe('acc-1');
    expect(state.refreshToken).toBe('ref-1');
    expect(state.isAuthenticated).toBe(true);
    expect(state.isAdmin).toBe(false);
    expect(state.user?.username).toBe('staff');
  });

  it('clears session and removes localStorage entry', () => {
    useAuthStore.getState().setSession({
      accessToken: 'acc-1',
      refreshToken: 'ref-1',
      user: STAFF_USER,
    });

    useAuthStore.getState().clearSession();
    const state = useAuthStore.getState();
    expect(state.isAuthenticated).toBe(false);
    expect(state.isAdmin).toBe(false);
    expect(state.user).toBeNull();
    expect(state.accessToken).toBeNull();
    expect(window.localStorage.getItem(AUTH_STORAGE_KEY)).toBeNull();
  });
});
