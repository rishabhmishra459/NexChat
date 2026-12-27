import React, { useEffect, useState } from 'react';
import { Users, ShieldAlert, FileText } from 'lucide-react';
import { api } from '../services/api';

export const AdminDashboardPage: React.FC = () => {
  const [overview, setOverview] = useState<{ totalUsers: number; openReports: number; auditEvents: number } | null>(null);
  const [users, setUsers] = useState<any[]>([]);
  const [reports, setReports] = useState<any[]>([]);
  const [auditLogs, setAuditLogs] = useState<any[]>([]);

  const load = () => {
    api.get('/admin/overview').then((r) => setOverview(r.data)).catch(() => {});
    api.get('/admin/users?size=20').then((r) => setUsers(r.data.items)).catch(() => {});
    api.get('/admin/reports?size=20').then((r) => setReports(r.data.items)).catch(() => {});
    api.get('/admin/audit-logs?size=20').then((r) => setAuditLogs(r.data.items)).catch(() => {});
  };

  useEffect(() => { load(); }, []);

  return (
    <div className="h-full overflow-y-auto p-6 lg:p-10 space-y-6 max-w-6xl mx-auto">
      <h1 className="text-2xl font-bold">Admin Dashboard</h1>

      <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
        <div className="rounded-2xl border border-white/10 bg-slate-900/70 p-5 flex items-center gap-4">
          <Users className="h-8 w-8 text-indigo-400" />
          <div><p className="text-xs text-slate-400">Total Users</p><p className="text-2xl font-bold">{overview?.totalUsers ?? '-'}</p></div>
        </div>
        <div className="rounded-2xl border border-white/10 bg-slate-900/70 p-5 flex items-center gap-4">
          <ShieldAlert className="h-8 w-8 text-amber-400" />
          <div><p className="text-xs text-slate-400">Open Reports</p><p className="text-2xl font-bold">{overview?.openReports ?? '-'}</p></div>
        </div>
        <div className="rounded-2xl border border-white/10 bg-slate-900/70 p-5 flex items-center gap-4">
          <FileText className="h-8 w-8 text-cyan-400" />
          <div><p className="text-xs text-slate-400">Audit Events</p><p className="text-2xl font-bold">{overview?.auditEvents ?? '-'}</p></div>
        </div>
      </div>

      <div className="rounded-2xl border border-white/10 bg-slate-900/70 p-6 space-y-3">
        <h2 className="font-semibold">User Management</h2>
        <div className="overflow-x-auto">
          <table className="w-full text-sm">
            <thead>
              <tr className="text-left text-xs text-slate-400 border-b border-white/10">
                <th className="pb-2">User</th><th className="pb-2">Email</th><th className="pb-2">Roles</th><th className="pb-2">Status</th><th className="pb-2 text-right">Action</th>
              </tr>
            </thead>
            <tbody>
              {users.map((u) => (
                <tr key={u.id} className="border-b border-white/5 last:border-0">
                  <td className="py-2.5 font-medium">{u.displayName}</td>
                  <td className="py-2.5 text-slate-400">{u.email}</td>
                  <td className="py-2.5 text-xs">{(u.roles || []).join(', ')}</td>
                  <td className="py-2.5 text-xs">{u.blockedByAdmin ? <span className="text-rose-400">Blocked</span> : <span className="text-emerald-400">Active</span>}</td>
                  <td className="py-2.5 text-right">
                    <button
                      onClick={async () => { await api.patch(`/admin/users/${u.id}/block?blocked=${!u.blockedByAdmin}`); load(); }}
                      className="text-xs px-3 py-1 rounded-lg border border-white/10 hover:bg-white/10"
                    >
                      {u.blockedByAdmin ? 'Unblock' : 'Block'}
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        <div className="rounded-2xl border border-white/10 bg-slate-900/70 p-6 space-y-2">
          <h2 className="font-semibold">Moderation Reports</h2>
          {reports.length === 0 ? <p className="text-xs text-slate-400">No reports.</p> : reports.map((r) => (
            <div key={r.id} className="flex items-center justify-between text-xs py-2 border-b border-white/5">
              <div><p className="font-medium">{r.reason}</p><p className="text-slate-400">{r.status}</p></div>
              {r.status === 'OPEN' && (
                <button onClick={async () => { await api.patch(`/admin/reports/${r.id}?status=RESOLVED`); load(); }} className="text-emerald-400">Resolve</button>
              )}
            </div>
          ))}
        </div>

        <div className="rounded-2xl border border-white/10 bg-slate-900/70 p-6 space-y-2">
          <h2 className="font-semibold">Recent Security Audit Logs</h2>
          {auditLogs.map((l) => (
            <div key={l.id} className="text-xs py-1.5 border-b border-white/5 flex justify-between">
              <span className={l.success ? 'text-slate-200' : 'text-rose-400'}>{l.action}</span>
              <span className="text-slate-500">{new Date(l.createdAt).toLocaleString()}</span>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};
