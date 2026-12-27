import React, { useEffect, useState } from 'react';
import { ShieldCheck, Laptop, Trash2 } from 'lucide-react';
import { api } from '../services/api';
import { useAuthStore } from '../store/authStore';

interface SessionItem {
  id: string;
  userAgent: string;
  ipAddress: string;
  lastUsedAt: string;
}

export const SecuritySettingsPage: React.FC = () => {
  const { user, setUser } = useAuthStore();
  const [sessions, setSessions] = useState<SessionItem[]>([]);
  const [mfaSetup, setMfaSetup] = useState<{ secret: string; otpAuthUri: string } | null>(null);
  const [code, setCode] = useState('');
  const [msg, setMsg] = useState('');

  const loadSessions = () => api.get<SessionItem[]>('/auth/sessions').then((r) => setSessions(r.data)).catch(() => {});
  useEffect(() => { loadSessions(); }, []);

  const setupMfa = async () => {
    const { data } = await api.post('/auth/mfa/setup');
    setMfaSetup(data);
  };

  const enableMfa = async () => {
    await api.post('/auth/mfa/enable', { code });
    if (user) setUser({ ...user, mfaEnabled: true });
    setMfaSetup(null);
    setCode('');
    setMsg('TOTP MFA enabled.');
  };

  const disableMfa = async () => {
    await api.post('/auth/mfa/disable', { code });
    if (user) setUser({ ...user, mfaEnabled: false });
    setCode('');
    setMsg('TOTP MFA disabled.');
  };

  return (
    <div className="h-full overflow-y-auto p-6 lg:p-10 max-w-3xl mx-auto space-y-6">
      <h1 className="text-2xl font-bold">Security Settings</h1>
      {msg && <div className="rounded-xl border border-emerald-500/30 bg-emerald-500/10 p-3 text-sm text-emerald-300">{msg}</div>}

      <div className="rounded-2xl border border-white/10 bg-slate-900/70 p-6 space-y-4">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-3">
            <ShieldCheck className={`h-6 w-6 ${user?.mfaEnabled ? 'text-emerald-400' : 'text-slate-400'}`} />
            <div>
              <h2 className="font-semibold">Two-Factor Authentication (TOTP)</h2>
              <p className="text-xs text-slate-400">{user?.mfaEnabled ? 'Enabled on your account' : 'Add an extra layer of protection'}</p>
            </div>
          </div>
          {!user?.mfaEnabled && !mfaSetup && (
            <button onClick={setupMfa} className="rounded-xl gradient-brand px-4 py-2 text-xs font-semibold text-white">Setup MFA</button>
          )}
        </div>

        {mfaSetup && (
          <div className="rounded-xl bg-slate-800/80 p-4 space-y-3 text-xs">
            <p className="text-slate-300">Add this secret key to Google Authenticator / Authy:</p>
            <code className="block p-2 rounded bg-slate-950 text-cyan-300 font-mono break-all">{mfaSetup.secret}</code>
            <div className="flex gap-2">
              <input value={code} onChange={(e) => setCode(e.target.value)} maxLength={6} placeholder="6-digit code" className="rounded-xl border border-white/10 bg-slate-900 px-3 py-2 text-sm" />
              <button onClick={enableMfa} className="rounded-xl gradient-brand px-4 py-2 text-sm font-semibold text-white">Verify & Enable</button>
            </div>
          </div>
        )}

        {user?.mfaEnabled && (
          <div className="flex gap-2">
            <input value={code} onChange={(e) => setCode(e.target.value)} maxLength={6} placeholder="6-digit code to disable" className="rounded-xl border border-white/10 bg-slate-800 px-3 py-2 text-sm" />
            <button onClick={disableMfa} className="rounded-xl border border-rose-500/40 text-rose-300 px-4 py-2 text-sm">Disable MFA</button>
          </div>
        )}
      </div>

      <div className="rounded-2xl border border-white/10 bg-slate-900/70 p-6 space-y-3">
        <h2 className="font-semibold flex items-center gap-2"><Laptop className="h-4 w-4 text-indigo-400" /> Active Sessions</h2>
        {sessions.map((s) => (
          <div key={s.id} className="flex items-center justify-between py-2.5 border-b border-white/5 last:border-0 text-sm">
            <div className="min-w-0">
              <p className="truncate font-medium">{s.userAgent || 'Browser session'}</p>
              <p className="text-xs text-slate-400">{s.ipAddress} · Last active {new Date(s.lastUsedAt).toLocaleString()}</p>
            </div>
            <button
              onClick={async () => { await api.delete(`/auth/sessions/${s.id}`); loadSessions(); }}
              className="p-2 rounded-lg text-rose-400 hover:bg-rose-500/10"
              title="Revoke session"
            >
              <Trash2 className="h-4 w-4" />
            </button>
          </div>
        ))}
      </div>
    </div>
  );
};
