import React, { useState } from 'react';
import { api } from '../services/api';
import { useAuthStore } from '../store/authStore';
import { Avatar } from '../components/Avatar';

export const ProfilePage: React.FC = () => {
  const { user, setUser } = useAuthStore();
  const [displayName, setDisplayName] = useState(user?.displayName || '');
  const [bio, setBio] = useState(user?.bio || '');
  const [avatarUrl, setAvatarUrl] = useState(user?.avatarUrl || '');
  const [saved, setSaved] = useState('');

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    const { data } = await api.patch('/users/me', { displayName, bio, avatarUrl });
    if (user) setUser({ ...user, displayName: data.displayName, bio: data.bio, avatarUrl: data.avatarUrl });
    setSaved('Profile updated successfully.');
    setTimeout(() => setSaved(''), 3000);
  };

  return (
    <div className="h-full overflow-y-auto p-6 lg:p-10 max-w-2xl mx-auto space-y-6">
      <h1 className="text-2xl font-bold">Profile</h1>
      <div className="rounded-2xl border border-white/10 bg-slate-900/70 p-6 flex items-center gap-4">
        <Avatar name={displayName || user?.displayName || 'U'} src={avatarUrl} size="lg" online />
        <div>
          <h2 className="text-lg font-bold">{user?.displayName}</h2>
          <p className="text-sm text-slate-400">@{user?.username} · {user?.email}</p>
          <span className="inline-block mt-1 text-[10px] px-2 py-0.5 rounded-full bg-emerald-500/15 text-emerald-300 font-semibold">
            {user?.emailVerified ? 'Email Verified' : 'Email Pending Verification'}
          </span>
        </div>
      </div>

      <form onSubmit={handleSave} className="rounded-2xl border border-white/10 bg-slate-900/70 p-6 space-y-4">
        <div>
          <label className="block text-xs text-slate-400 mb-1">Display name</label>
          <input value={displayName} onChange={(e) => setDisplayName(e.target.value)} className="w-full rounded-xl border border-white/10 bg-slate-800 px-3 py-2 text-sm" />
        </div>
        <div>
          <label className="block text-xs text-slate-400 mb-1">Bio</label>
          <textarea rows={3} value={bio} onChange={(e) => setBio(e.target.value)} className="w-full rounded-xl border border-white/10 bg-slate-800 px-3 py-2 text-sm" />
        </div>
        <div>
          <label className="block text-xs text-slate-400 mb-1">Avatar URL</label>
          <input value={avatarUrl} onChange={(e) => setAvatarUrl(e.target.value)} className="w-full rounded-xl border border-white/10 bg-slate-800 px-3 py-2 text-sm" />
        </div>
        {saved && <p className="text-sm text-emerald-400">{saved}</p>}
        <button type="submit" className="rounded-xl gradient-brand px-5 py-2 text-sm font-semibold text-white">Save Changes</button>
      </form>
    </div>
  );
};
