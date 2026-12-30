import { create } from 'zustand';
import type { AuthUser } from '../types';

const SESSION_FLAG = 'nexchat_has_session';

export function hasStoredSession(): boolean {
  try {
    return localStorage.getItem(SESSION_FLAG) === '1';
  } catch {
    return false;
  }
}

interface AuthState {
  user: AuthUser | null;
  accessToken: string | null;
  theme: 'dark' | 'light';
  setAuth: (accessToken: string, user: AuthUser) => void;
  setUser: (user: AuthUser | null) => void;
  clearAuth: () => void;
  toggleTheme: () => void;
}

export const useAuthStore = create<AuthState>((set) => ({
  user: null,
  accessToken: null,
  theme: 'dark',
  setAuth: (accessToken, user) => {
    document.documentElement.classList.toggle('dark', user.themePreference !== 'light');
    try {
      localStorage.setItem(SESSION_FLAG, '1');
    } catch {
    }
    set({ accessToken, user, theme: user.themePreference === 'light' ? 'light' : 'dark' });
  },
  setUser: (user) => set({ user }),
  clearAuth: () => {
    try {
      localStorage.removeItem(SESSION_FLAG);
    } catch {
    }
    set({ accessToken: null, user: null });
  },
  toggleTheme: () =>
    set((state) => {
      const next = state.theme === 'dark' ? 'light' : 'dark';
      document.documentElement.classList.toggle('dark', next === 'dark');
      return { theme: next };
    }),
}));
