import React, { useEffect, useState } from 'react';
import { Moon, Sun, UserX } from 'lucide-react';
import { api } from '../services/api';
import { useAuthStore } from '../store/authStore';
import type { UserSummary } from '../types';

export const SettingsPage: React.FC = () => {
  const { theme, toggleTheme } = useAuthStore();
  const [blocked, setBlocked] = useState<UserSummary[]>([]);

  const loadBlocked = () => api.get<UserSummary[]>('/users/me/blocked').then((r) => setBlocked(r.data)).catch(() => {});
  useEffect(() => { loadBlocked(); }, []);

  return (
    <div className="h-full overflow-y-auto p-6 lg:p-10 max-w-2xl mx-auto space-y-6">
      <h1 className="text-2xl font-bold">Settings</h1>

      <div className="rounded-2xl border border-white/10 bg-slate-900/70 p-6 flex items-center justify-between">
        <div>
          <h2 className="font-semibold">Appearance</h2>
          <p className="text-xs text-slate-400">Switch between dark and light themes.</p>
        </div>
        <button
          onClick={() => {
            const next = theme === 'dark' ? 'light' : 'dark';
            toggleTheme();
            api.patch('/users/me', { themePreference: next }).catch(() => {});
          }}
          className="inline-flex items-center gap-2 rounded-xl border border-white/10 bg-slate-800 px-4 py-2 text-sm"
        >
          {theme === 'dark' ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />}
          {theme === 'dark' ? 'Light mode' : 'Dark mode'}
        </button>
      </div>

      <div className="rounded-2xl border border-white/10 bg-slate-900/70 p-6 space-y-3">
        <h2 className="font-semibold flex items-center gap-2"><UserX className="h-4 w-4 text-rose-400" /> Blocked Users</h2>
        {blocked.length === 0 ? (
          <p className="text-sm text-slate-400">You have not blocked any users.</p>
        ) : (
          blocked.map((u) => (
            <div key={u.id} className="flex items-center justify-between py-2 border-b border-white/5 last:border-0">
              <span className="text-sm">{u.displayName} (@{u.username})</span>
              <button
                onClick={async () => { await api.delete(`/users/${u.id}/block`); loadBlocked(); }}
                className="text-xs text-indigo-400 hover:text-indigo-300"
              >
                Unblock
              </button>
            </div>
          ))
        )}
      </div>
    </div>
  );
};
