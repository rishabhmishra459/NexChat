import React, { useEffect, useState } from 'react';
import { Phone, Video, Clock, Radio } from 'lucide-react';
import { useNavigate } from 'react-router-dom';
import { api } from '../services/api';
import { useAuthStore } from '../store/authStore';
import type { CallHistoryItem, Conversation } from '../types';
import { Avatar } from '../components/Avatar';

export const CallsPage: React.FC = () => {
  const user = useAuthStore((s) => s.user);
  const navigate = useNavigate();
  const [history, setHistory] = useState<CallHistoryItem[]>([]);
  const [contacts, setContacts] = useState<Conversation[]>([]);
  const [iceCount, setIceCount] = useState<number>(0);

  useEffect(() => {
    api.get<CallHistoryItem[]>('/calls/history').then((r) => setHistory(r.data)).catch(() => {});
    api.get<Conversation[]>('/conversations?archived=false').then((r) => {
      setContacts(r.data.filter((c) => c.type === 'DIRECT'));
    }).catch(() => {});
    api.get<{ iceServers: unknown[] }>('/calls/ice-servers').then((r) => setIceCount(r.data.iceServers.length)).catch(() => {});
  }, []);

  return (
    <div className="h-full overflow-y-auto p-6 lg:p-10 max-w-4xl mx-auto space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold flex items-center gap-2">
            <Phone className="h-6 w-6 text-indigo-400" /> Voice &amp; Video Calls
          </h1>
          <p className="text-sm text-slate-400">
            WebRTC peer-to-peer calling with WebSocket STOMP signaling.
          </p>
        </div>
        <div className="rounded-xl border border-white/10 bg-slate-900/70 px-4 py-2 text-xs flex items-center gap-2">
          <Radio className="h-3.5 w-3.5 text-emerald-400" />
          <span className="text-slate-300">{iceCount} STUN/TURN server{iceCount === 1 ? '' : 's'} active</span>
        </div>
      </div>

      <div className="rounded-2xl border border-white/10 bg-slate-900/70 p-6 space-y-3">
        <h2 className="font-semibold text-sm uppercase tracking-wider text-slate-400">Start a 2-Way Call</h2>
        {contacts.length === 0 ? (
          <div className="text-sm text-slate-400 space-y-2">
            <p>Start a 1:1 Direct Chat with another registered user first to enable audio/video calling.</p>
            <button onClick={() => navigate('/chat')} className="rounded-xl gradient-brand px-4 py-2 text-xs font-semibold text-white">
              Go to Chats
            </button>
          </div>
        ) : (
          <div className="space-y-2">
            {contacts.map((c) => {
              const peer = c.members.find((m) => m.userId !== user?.id);
              return (
                <div key={c.id} className="flex items-center justify-between p-3 rounded-xl bg-slate-800/50 border border-white/5">
                  <div className="flex items-center gap-3">
                    <Avatar name={c.title} size="sm" online={peer?.online} />
                    <div>
                      <p className="text-sm font-medium">{c.title}</p>
                      <p className="text-xs text-slate-400">{peer?.online ? 'Online' : 'Offline'}</p>
                    </div>
                  </div>
                  <div className="flex gap-2">
                    <button onClick={() => navigate('/chat')} className="p-2 rounded-lg bg-emerald-600/20 text-emerald-300 hover:bg-emerald-600/30" title="Voice Call in Chat">
                      <Phone className="h-4 w-4" />
                    </button>
                    <button onClick={() => navigate('/chat')} className="p-2 rounded-lg bg-indigo-600/20 text-indigo-300 hover:bg-indigo-600/30" title="Video Call in Chat">
                      <Video className="h-4 w-4" />
                    </button>
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </div>

      <div className="rounded-2xl border border-white/10 bg-slate-900/70 p-6 space-y-3">
        <h2 className="font-semibold flex items-center gap-2"><Clock className="h-4 w-4 text-indigo-400" /> Call History</h2>
        {history.length === 0 ? (
          <p className="text-sm text-slate-400">No calls recorded yet.</p>
        ) : (
          <div className="divide-y divide-white/5">
            {history.map((h) => (
              <div key={h.id} className="py-3 flex items-center justify-between text-sm">
                <div className="flex items-center gap-3">
                  {h.callType === 'VIDEO' ? <Video className="h-4 w-4 text-indigo-400" /> : <Phone className="h-4 w-4 text-emerald-400" />}
                  <div>
                    <p className="font-medium">{h.callType === 'VIDEO' ? 'Video Call' : 'Voice Call'} · {h.callerId === user?.id ? 'Outgoing' : 'Incoming'}</p>
                    <p className="text-xs text-slate-400">{new Date(h.startedAt).toLocaleString()}</p>
                  </div>
                </div>
                <div className="text-right text-xs">
                  <p className="font-semibold">{h.status}</p>
                  {h.durationSec > 0 && <p className="text-slate-400">{h.durationSec}s</p>}
                </div>
              </div>
            ))}
          </div>
        )}
      </div>
    </div>
  );
};
