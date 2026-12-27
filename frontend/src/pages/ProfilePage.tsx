import React, { useRef, useState } from 'react';
import { Camera, Loader2 } from 'lucide-react';
import { api } from '../services/api';
import { useAuthStore } from '../store/authStore';
import { Avatar } from '../components/Avatar';

export const ProfilePage: React.FC = () => {
  const { user, setUser } = useAuthStore();
  const [displayName, setDisplayName] = useState(user?.displayName || '');
  const [bio, setBio] = useState(user?.bio || '');
  const [avatarUrl, setAvatarUrl] = useState(user?.avatarUrl || '');
  const [saved, setSaved] = useState('');
  const [error, setError] = useState('');
  const [uploading, setUploading] = useState(false);
  const fileRef = useRef<HTMLInputElement | null>(null);

  const handleAvatarUpload = async (file: File) => {
    setError('');
    setSaved('');
    setUploading(true);
    try {
      const fd = new FormData();
      fd.append('file', file);
      const { data } = await api.post<{ avatarUrl: string }>('/attachments/avatar', fd);
      const url = data.avatarUrl;
      setAvatarUrl(url);
      await api.patch('/users/me', { displayName, bio, avatarUrl: url });
      if (user) setUser({ ...user, avatarUrl: url });
      setSaved('Profile picture updated!');
      setTimeout(() => setSaved(''), 3000);
    } catch (err: any) {
      setError(err.response?.data?.message || 'Failed to upload profile picture.');
    } finally {
      setUploading(false);
    }
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    try {
      const { data } = await api.patch('/users/me', { displayName, bio, avatarUrl });
      if (user) setUser({ ...user, displayName: data.displayName, bio: data.bio, avatarUrl: data.avatarUrl });
      setSaved('Profile updated successfully.');
      setTimeout(() => setSaved(''), 3000);
    } catch (err: any) {
      setError(err.response?.data?.message || 'Could not update profile.');
    }
  };

  return (
    <div className="h-full overflow-y-auto p-6 lg:p-10 max-w-2xl mx-auto space-y-6">
      <h1 className="text-2xl font-bold">Profile</h1>
      <div className="rounded-2xl border border-white/10 bg-slate-900/70 p-6 flex flex-wrap items-center gap-5">
        <div className="relative">
          <Avatar name={displayName || user?.displayName || 'U'} src={avatarUrl} size="lg" online />
          <input
            type="file"
            accept="image/png,image/jpeg,image/webp,image/gif"
            ref={fileRef}
            className="hidden"
            onChange={(e) => {
              const f = e.target.files?.[0];
              if (f) void handleAvatarUpload(f);
              e.target.value = '';
            }}
          />
          <button
            type="button"
            disabled={uploading}
            onClick={() => fileRef.current?.click()}
            title="Upload profile picture"
            className="absolute -bottom-1 -right-1 h-7 w-7 rounded-full gradient-brand text-white flex items-center justify-center shadow-lg border border-slate-900 hover:opacity-90 disabled:opacity-60"
          >
            {uploading ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <Camera className="h-3.5 w-3.5" />}
          </button>
        </div>

        <div className="flex-1 min-w-0">
          <h2 className="text-lg font-bold truncate">{user?.displayName}</h2>
          <p className="text-sm text-slate-400 truncate">@{user?.username} · {user?.email}</p>
          <div className="flex items-center gap-2 mt-2">
            <span className="inline-block text-[10px] px-2 py-0.5 rounded-full bg-emerald-500/15 text-emerald-300 font-semibold">
              {user?.emailVerified ? 'Email Verified' : 'Email Pending Verification'}
            </span>
            <button
              type="button"
              onClick={() => fileRef.current?.click()}
              disabled={uploading}
              className="text-[11px] font-medium text-indigo-400 hover:text-indigo-300"
            >
              {uploading ? 'Uploading...' : 'Change photo'}
            </button>
          </div>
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
          <label className="block text-xs text-slate-400 mb-1">Avatar URL (optional)</label>
          <input value={avatarUrl} onChange={(e) => setAvatarUrl(e.target.value)} placeholder="Upload a photo above or paste an image URL" className="w-full rounded-xl border border-white/10 bg-slate-800 px-3 py-2 text-sm" />
        </div>
        {error && <p className="text-sm text-rose-400">{error}</p>}
        {saved && <p className="text-sm text-emerald-400">{saved}</p>}
        <button type="submit" className="rounded-xl gradient-brand px-5 py-2 text-sm font-semibold text-white">Save Changes</button>
      </form>
    </div>
  );
};
