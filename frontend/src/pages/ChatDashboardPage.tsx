import React, { useEffect, useRef, useState } from 'react';
import { motion, AnimatePresence } from 'framer-motion';
import {
  Search, Plus, Users, Sparkles, Send, Paperclip, Phone, Video,
  Archive, MoreVertical, Reply, Edit3, Trash2, CheckCheck, Smile, X,
  Image as ImageIcon, Palette, FileText, Download
} from 'lucide-react';
import { api } from '../services/api';
import { useAuthStore } from '../store/authStore';
import { useStompClient } from '../hooks/useStompClient';
import { Avatar } from '../components/Avatar';
import { CallModal, type ActiveCallSession, type WebRtcSignalEvent } from '../components/CallModal';
import type { Conversation, Message, PageResponse, UserSummary } from '../types';

const QUICK_EMOJIS = ['👍', '❤️', '😂', '🚀', '🙏'];

const CHAT_THEMES = {
  midnight: {
    label: 'Midnight',
    swatch: 'from-indigo-500 to-purple-600',
    bubble: 'bg-gradient-to-br from-indigo-500 via-purple-500 to-cyan-500 text-white',
    canvas: 'bg-transparent',
  },
  ocean: {
    label: 'Ocean',
    swatch: 'from-sky-500 to-cyan-500',
    bubble: 'bg-gradient-to-br from-sky-600 to-cyan-500 text-white',
    canvas: 'bg-gradient-to-b from-sky-950/35 to-cyan-950/20',
  },
  emerald: {
    label: 'Emerald',
    swatch: 'from-emerald-500 to-teal-500',
    bubble: 'bg-gradient-to-br from-emerald-600 to-teal-500 text-white',
    canvas: 'bg-gradient-to-b from-emerald-950/35 to-teal-950/20',
  },
  sunset: {
    label: 'Sunset',
    swatch: 'from-rose-500 to-amber-500',
    bubble: 'bg-gradient-to-br from-rose-500 to-orange-500 text-white',
    canvas: 'bg-gradient-to-b from-rose-950/30 to-amber-950/15',
  },
  minimal: {
    label: 'Minimal',
    swatch: 'from-slate-500 to-slate-700',
    bubble: 'bg-slate-700 text-white',
    canvas: 'bg-slate-900/20',
  },
} as const;

type ChatThemeKey = keyof typeof CHAT_THEMES;

function parseAttachmentContent(content: string): { name: string; url: string } | null {
  if (!content) return null;
  if (content.includes('|')) {
    const idx = content.indexOf('|');
    const name = content.slice(0, idx).trim();
    const url = content.slice(idx + 1).trim();
    if (url.startsWith('/api/v1/attachments/') || url.startsWith('http://') || url.startsWith('https://')) {
      return { name: name || 'file', url };
    }
  }
  if (content.startsWith('/api/v1/attachments/')) {
    return { name: 'Attachment', url: content };
  }
  return null;
}

export const ChatDashboardPage: React.FC = () => {
  const user = useAuthStore((s) => s.user);
  const [conversations, setConversations] = useState<Conversation[]>([]);
  const [activeId, setActiveId] = useState<string | null>(null);
  const [messages, setMessages] = useState<Message[]>([]);
  const [composer, setComposer] = useState('');
  const [replyTo, setReplyTo] = useState<Message | null>(null);
  const [editing, setEditing] = useState<Message | null>(null);
  const [searchTerm, setSearchTerm] = useState('');
  const [showArchived, setShowArchived] = useState(false);
  const [typingUser, setTypingUser] = useState<string | null>(null);
  const [uploadPct, setUploadPct] = useState<number | null>(null);
  const [showNewModal, setShowNewModal] = useState<'direct' | 'group' | null>(null);
  const [userQuery, setUserQuery] = useState('');
  const [foundUsers, setFoundUsers] = useState<UserSummary[]>([]);
  const [groupTitle, setGroupTitle] = useState('');
  const [selectedGroupIds, setSelectedGroupIds] = useState<string[]>([]);
  const [error, setError] = useState('');
  const [activeCall, setActiveCall] = useState<ActiveCallSession | null>(null);
  const [bufferedSignals, setBufferedSignals] = useState<WebRtcSignalEvent[]>([]);
  const [chatTheme, setChatTheme] = useState<ChatThemeKey>(() => {
    const saved = typeof window !== 'undefined' ? localStorage.getItem('nexchat_chat_theme') : null;
    return saved && saved in CHAT_THEMES ? (saved as ChatThemeKey) : 'emerald';
  });
  const [showThemeMenu, setShowThemeMenu] = useState(false);
  const [previewImage, setPreviewImage] = useState<string | null>(null);
  const signalHandlerRef = useRef<((sig: WebRtcSignalEvent) => void) | null>(null);
  const fileRef = useRef<HTMLInputElement | null>(null);
  const imageRef = useRef<HTMLInputElement | null>(null);
  const bottomRef = useRef<HTMLDivElement | null>(null);

  const selectTheme = (t: ChatThemeKey) => {
    setChatTheme(t);
    localStorage.setItem('nexchat_chat_theme', t);
    setShowThemeMenu(false);
  };

  const activeConv = conversations.find((c) => c.id === activeId) || null;

  const loadConversations = async () => {
    try {
      const { data } = await api.get<Conversation[]>(`/conversations?archived=${showArchived}`);
      setConversations(data);
      if (!activeId && data.length > 0) setActiveId(data[0].id);
    } catch {
      setError('Failed to load conversations.');
    }
  };

  const loadMessages = async (convId: string) => {
    try {
      const { data } = await api.get<PageResponse<Message>>(`/conversations/${convId}/messages?size=50`);
      setMessages([...data.items].reverse());
    } catch {
      setError('Failed to load messages.');
    }
  };

  useEffect(() => {
    loadConversations();
  }, [showArchived]);

  useEffect(() => {
    if (activeId) loadMessages(activeId);
  }, [activeId]);

  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages.length]);

  const { connected, sendTyping, sendSignal } = useStompClient(
    activeId,
    (evt) => {
      const msg = evt.message as Message | undefined;
      if (!msg) return;
      if (evt.event === 'MESSAGE_CREATED') {
        setMessages((prev) => (prev.some((m) => m.id === msg.id) ? prev : [...prev, msg]));
      } else if (evt.event === 'MESSAGE_UPDATED' || evt.event === 'MESSAGE_DELETED' || evt.event === 'MESSAGE_REACTION') {
        setMessages((prev) => prev.map((m) => (m.id === msg.id ? msg : m)));
      }
    },
    (evt) => {
      if (evt.userId !== user?.id) {
        setTypingUser(evt.typing ? evt.username : null);
      }
    },
    (evt) => {
      if (evt.event === 'INCOMING_CALL' && evt.call) {
        const c = evt.call as any;
        setActiveCall({
          callId: c.id,
          conversationId: c.conversationId,
          peerId: c.callerId,
          peerName: (evt.callerName as string) || 'Caller',
          callType: c.callType === 'VIDEO' ? 'VIDEO' : 'VOICE',
          direction: 'incoming',
          status: 'RINGING',
        });
      } else if (evt.event === 'CALL_STATUS' && evt.call) {
        const c = evt.call as any;
        if (c.status === 'ENDED' || c.status === 'REJECTED' || c.status === 'MISSED') {
          setActiveCall(null);
          setBufferedSignals([]);
        } else if (c.status === 'ACCEPTED') {
          setActiveCall((prev) => (prev ? { ...prev, status: 'CONNECTED' } : null));
        }
      } else if (evt.event === 'WEBRTC_SIGNAL') {
        const sig: WebRtcSignalEvent = {
          callId: evt.callId as string,
          fromUserId: evt.fromUserId as string,
          signalType: evt.signalType as string,
          payload: evt.payload,
        };
        if (signalHandlerRef.current) {
          signalHandlerRef.current(sig);
        } else {
          setBufferedSignals((prev) => [...prev, sig]);
        }
      }
    },
    (evt) => {
      if (evt.event === 'MESSAGE_CREATED') {
        const msg = evt.message as Message | undefined;
        if (msg && msg.conversationId === activeId) {
          setMessages((prev) => (prev.some((m) => m.id === msg.id) ? prev : [...prev, msg]));
        }
        void loadConversations();
      }
    }
  );

  const handleSend = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!activeId || !composer.trim()) return;
    setError('');
    try {
      if (editing) {
        const { data } = await api.patch<Message>(`/conversations/${activeId}/messages/${editing.id}`, {
          content: composer.trim(),
        });
        setMessages((prev) => prev.map((m) => (m.id === data.id ? data : m)));
        setEditing(null);
      } else if (activeConv?.type === 'AI') {
        const prompt = composer.trim();
        setComposer('');
        await api.post('/ai/chat', { conversationId: activeId, prompt });
        await loadMessages(activeId);
        return;
      } else {
        const { data } = await api.post<Message>(`/conversations/${activeId}/messages`, {
          content: composer.trim(),
          replyToId: replyTo?.id,
        });
        setMessages((prev) => (prev.some((m) => m.id === data.id) ? prev : [...prev, data]));
        setReplyTo(null);
      }
      setComposer('');
      sendTyping(false);
    } catch (err: any) {
      setError(err.response?.data?.message || 'Message failed to send.');
    }
  };

  const handleDelete = async (msgId: string) => {
    if (!activeId) return;
    await api.delete(`/conversations/${activeId}/messages/${msgId}`);
    setMessages((prev) => prev.map((m) => (m.id === msgId ? { ...m, deleted: true, content: '' } : m)));
  };

  const handleReaction = async (msgId: string, emoji: string) => {
    if (!activeId) return;
    const { data } = await api.post<Message>(`/conversations/${activeId}/messages/${msgId}/reactions`, { emoji });
    setMessages((prev) => prev.map((m) => (m.id === data.id ? data : m)));
  };

  const handleFileUpload = async (file: File) => {
    if (!activeId) return;
    const fd = new FormData();
    fd.append('conversationId', activeId);
    fd.append('file', file);
    setUploadPct(0);
    try {
      const { data } = await api.post('/attachments/upload', fd, {
        onUploadProgress: (e) => {
          if (e.total) setUploadPct(Math.round((e.loaded * 100) / e.total));
        },
      });
      await api.post(`/conversations/${activeId}/messages`, {
        content: `${data.originalName}|${data.signedDownloadUrl}`,
        type: data.contentType.startsWith('image/') ? 'IMAGE' : 'FILE',
      });
      await loadMessages(activeId);
    } catch (err: any) {
      setError(err.response?.data?.message || 'File upload failed.');
    } finally {
      setUploadPct(null);
    }
  };

  const startCall = async (type: 'VOICE' | 'VIDEO') => {
    if (!activeConv || activeConv.type !== 'DIRECT') {
      setError('Audio and video calls are available in 1:1 Direct chats. Click + to start a direct chat with another user.');
      return;
    }
    const peer = activeConv.members.find((m) => m.userId !== user?.id);
    if (!peer) return;
    try {
      const { data } = await api.post('/calls', { conversationId: activeConv.id, calleeId: peer.userId, callType: type });
      setError('');
      setActiveCall({
        callId: data.id,
        conversationId: activeConv.id,
        peerId: peer.userId,
        peerName: peer.displayName,
        callType: type,
        direction: 'outgoing',
        status: 'RINGING',
      });
    } catch (err: any) {
      setError(err.response?.data?.message || 'Could not start call.');
    }
  };

  const searchUsers = async (q: string) => {
    setUserQuery(q);
    const { data } = await api.get<PageResponse<UserSummary>>(`/users/search?q=${encodeURIComponent(q)}`);
    setFoundUsers(data.items);
  };

  const createDirect = async (targetUserId: string) => {
    const { data } = await api.post<Conversation>('/conversations/direct', { targetUserId });
    setShowNewModal(null);
    await loadConversations();
    setActiveId(data.id);
  };

  const createGroup = async () => {
    if (!groupTitle.trim() || selectedGroupIds.length === 0) return;
    const { data } = await api.post<Conversation>('/conversations/group', {
      title: groupTitle.trim(),
      memberIds: selectedGroupIds,
    });
    setGroupTitle('');
    setSelectedGroupIds([]);
    setShowNewModal(null);
    await loadConversations();
    setActiveId(data.id);
  };

  const createAiChat = async () => {
    const { data } = await api.post<Conversation>('/conversations/ai');
    await loadConversations();
    setActiveId(data.id);
  };

  const filteredConvs = conversations.filter((c) =>
    (c.title || '').toLowerCase().includes(searchTerm.toLowerCase())
  );

  return (
    <div className="h-full flex bg-white dark:bg-[#070b0e]">
      <aside className="w-80 shrink-0 border-r border-slate-200 dark:border-white/[0.07] flex flex-col bg-slate-50/70 dark:bg-[#0b1116]">
        <div className="p-4 border-b border-slate-200 dark:border-white/[0.07] space-y-3">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <h1 className="text-lg font-bold tracking-tight">Messages</h1>
              <span
                title={connected ? 'Real-time connected' : 'Connecting to real-time server...'}
                className={`h-2 w-2 rounded-full ${connected ? 'bg-emerald-400' : 'bg-amber-400 animate-pulse'}`}
              />
            </div>
            <div className="flex gap-1.5">
              <button onClick={createAiChat} title="New AI Chat" className="p-2 rounded-lg hover:bg-teal-500/15 text-teal-400 transition">
                <Sparkles className="h-4 w-4" />
              </button>
              <button onClick={() => { setShowNewModal('group'); searchUsers(''); }} title="New Group" className="p-2 rounded-lg hover:bg-white/10">
                <Users className="h-4 w-4" />
              </button>
              <button onClick={() => { setShowNewModal('direct'); searchUsers(''); }} title="New Direct Chat" className="p-2 rounded-lg gradient-brand text-white hover:opacity-90 glow-brand transition">
                <Plus className="h-4 w-4" />
              </button>
            </div>
          </div>

          <div className="relative">
            <Search className="absolute left-3 top-2.5 h-4 w-4 text-slate-400" />
            <input
              value={searchTerm}
              onChange={(e) => setSearchTerm(e.target.value)}
              placeholder="Search conversations..."
              className="w-full rounded-xl border border-slate-200 dark:border-white/10 bg-white dark:bg-slate-800/70 pl-9 pr-3 py-2 text-sm focus:outline-none focus:border-indigo-500"
            />
          </div>

          <button
            onClick={() => setShowArchived((v) => !v)}
            className="text-xs font-medium text-slate-500 hover:text-indigo-400 flex items-center gap-1.5"
          >
            <Archive className="h-3.5 w-3.5" />
            {showArchived ? 'Showing archived — view active' : 'View archived'}
          </button>
        </div>

        <div className="flex-1 overflow-y-auto scrollbar-thin p-2 space-y-1">
          {filteredConvs.length === 0 ? (
            <div className="p-6 text-center text-sm text-slate-400">
              No conversations yet. Start a direct chat, group, or AI session.
            </div>
          ) : (
            filteredConvs.map((c) => {
              const peer = c.members.find((m) => m.userId !== user?.id);
              const isActive = c.id === activeId;
              return (
                <button
                  key={c.id}
                  onClick={() => setActiveId(c.id)}
                  className={`w-full flex items-center gap-3 p-3 rounded-xl text-left transition ${
                    isActive
                      ? 'bg-emerald-500/15 border border-emerald-500/30 shadow-sm'
                      : 'hover:bg-slate-200/50 dark:hover:bg-white/[0.04] border border-transparent'
                  }`}
                >
                  <Avatar name={c.title} src={c.type === 'DIRECT' ? peer?.avatarUrl : c.avatarUrl} online={c.type === 'DIRECT' ? peer?.online : undefined} isAi={c.type === 'AI'} />
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center justify-between gap-2">
                      <span className="font-semibold text-sm truncate">{c.title}</span>
                      {c.unreadCount > 0 && (
                        <span className="px-2 py-0.5 text-[10px] font-bold rounded-full bg-indigo-600 text-white">
                          {c.unreadCount}
                        </span>
                      )}
                    </div>
                    <p className="text-xs text-slate-400 truncate mt-0.5">
                      {c.lastMessagePreview || (c.type === 'AI' ? 'Powered by Spring AI' : 'No messages yet')}
                    </p>
                  </div>
                </button>
              );
            })
          )}
        </div>
      </aside>

      <section className="flex-1 flex flex-col min-w-0">
        {activeConv ? (
          <>
            <header className="h-16 px-6 border-b border-slate-200 dark:border-white/10 flex items-center justify-between bg-white/80 dark:bg-slate-900/60 glass">
              <div className="flex items-center gap-3 min-w-0">
                <Avatar
                  name={activeConv.title}
                  src={activeConv.type === 'DIRECT' ? activeConv.members.find((m) => m.userId !== user?.id)?.avatarUrl : activeConv.avatarUrl}
                  isAi={activeConv.type === 'AI'}
                />
                <div className="min-w-0">
                  <div className="flex items-center gap-2">
                    <h2 className="font-semibold truncate">{activeConv.title}</h2>
                    {activeConv.type === 'AI' && (
                      <span className="text-[10px] px-2 py-0.5 rounded-full bg-indigo-500/20 text-indigo-300 font-semibold">
                        AI Assistant
                      </span>
                    )}
                  </div>
                  <p className="text-xs text-slate-400">
                    {typingUser
                      ? `${typingUser} is typing...`
                      : `${activeConv.members.length} participant${activeConv.members.length === 1 ? '' : 's'}`}
                  </p>
                </div>
              </div>

              <div className="flex items-center gap-1.5 relative">
                <button
                  onClick={() => setShowThemeMenu((v) => !v)}
                  title="Change Chat Theme"
                  className="p-2 rounded-xl hover:bg-white/10 text-slate-400 hover:text-white"
                >
                  <Palette className="h-4 w-4" />
                </button>
                {showThemeMenu && (
                  <div className="absolute right-0 top-11 z-40 w-44 rounded-2xl border border-white/10 bg-slate-900/95 glass p-2 shadow-2xl space-y-1">
                    <p className="px-2 py-1 text-[10px] font-semibold uppercase tracking-wider text-slate-400">Chat Theme</p>
                    {(Object.keys(CHAT_THEMES) as ChatThemeKey[]).map((key) => {
                      const t = CHAT_THEMES[key];
                      return (
                        <button
                          key={key}
                          onClick={() => selectTheme(key)}
                          className={`w-full flex items-center gap-2.5 px-2.5 py-1.5 rounded-xl text-xs transition ${
                            chatTheme === key ? 'bg-white/10 text-white font-semibold' : 'text-slate-300 hover:bg-white/5'
                          }`}
                        >
                          <span className={`h-3.5 w-3.5 rounded-full bg-gradient-to-br ${t.swatch}`} />
                          {t.label}
                        </button>
                      );
                    })}
                  </div>
                )}
                <button
                  onClick={() => startCall('VOICE')}
                  title={activeConv.type === 'DIRECT' ? 'Start Voice Call' : 'Voice Call (1:1 Direct Chats only)'}
                  className={`p-2 rounded-xl transition ${
                    activeConv.type === 'DIRECT'
                      ? 'hover:bg-emerald-500/20 text-emerald-400 hover:text-emerald-300'
                      : 'text-slate-500/60 hover:bg-white/5 hover:text-slate-300'
                  }`}
                >
                  <Phone className="h-4 w-4" />
                </button>
                <button
                  onClick={() => startCall('VIDEO')}
                  title={activeConv.type === 'DIRECT' ? 'Start Video Call' : 'Video Call (1:1 Direct Chats only)'}
                  className={`p-2 rounded-xl transition ${
                    activeConv.type === 'DIRECT'
                      ? 'hover:bg-indigo-500/20 text-indigo-400 hover:text-indigo-300'
                      : 'text-slate-500/60 hover:bg-white/5 hover:text-slate-300'
                  }`}
                >
                  <Video className="h-4 w-4" />
                </button>
                <button
                  onClick={async () => {
                    await api.patch(`/conversations/${activeConv.id}/archive?archived=${!activeConv.archived}`);
                    await loadConversations();
                  }}
                  title="Archive conversation"
                  className="p-2 rounded-xl hover:bg-white/10 text-slate-400 hover:text-white"
                >
                  <Archive className="h-4 w-4" />
                </button>
                <button className="p-2 rounded-xl hover:bg-white/10 text-slate-400">
                  <MoreVertical className="h-4 w-4" />
                </button>
              </div>
            </header>

            {error && (
              <div className="mx-6 mt-3 rounded-xl border border-rose-500/30 bg-rose-500/10 px-4 py-2 text-xs text-rose-300 flex justify-between">
                <span>{error}</span>
                <button onClick={() => setError('')}><X className="h-3.5 w-3.5" /></button>
              </div>
            )}

            <div className={`flex-1 overflow-y-auto scrollbar-thin p-6 space-y-4 transition-colors ${CHAT_THEMES[chatTheme].canvas}`}>
              <AnimatePresence initial={false}>
                {messages.map((m) => {
                  const mine = m.senderId === user?.id && !m.aiGenerated;
                  const att = (m.type === 'IMAGE' || m.type === 'FILE') ? parseAttachmentContent(m.content) : null;
                  return (
                      <motion.div
                      key={m.id}
                      initial={{ opacity: 0, y: 6 }}
                      animate={{ opacity: 1, y: 0 }}
                      transition={{ duration: 0.14 }}
                      className={`group flex gap-2.5 ${mine ? 'justify-end' : 'justify-start'}`}
                    >
                      {!mine && <Avatar name={m.senderName} src={m.senderAvatar} size="sm" isAi={m.aiGenerated} />}
                      <div className={`max-w-[72%] space-y-1 ${mine ? 'items-end' : 'items-start'} flex flex-col`}>
                        <div
                          className={`rounded-2xl ${att && m.type === 'IMAGE' ? 'p-1.5' : 'px-4 py-2.5'} text-sm shadow-sm ${
                            mine
                              ? `${CHAT_THEMES[chatTheme].bubble} rounded-br-sm`
                              : m.aiGenerated
                              ? 'bg-indigo-950/80 border border-indigo-500/30 text-indigo-100 rounded-bl-sm'
                              : 'bg-slate-200/80 dark:bg-slate-800 text-slate-900 dark:text-slate-100 rounded-bl-sm'
                          }`}
                        >
                          {m.aiGenerated && (
                            <div className="flex items-center gap-1 text-[10px] font-semibold uppercase tracking-wider text-cyan-300 mb-1">
                              <Sparkles className="h-3 w-3" /> Generated by AI
                            </div>
                          )}
                          {m.deleted ? (
                            <span className="italic opacity-60">This message was deleted</span>
                          ) : att && m.type === 'IMAGE' ? (
                            <img
                              src={att.url}
                              alt={att.name}
                              onClick={() => setPreviewImage(att.url)}
                              className="max-h-72 max-w-xs rounded-xl object-cover cursor-pointer hover:opacity-95 transition"
                            />
                          ) : att && m.type === 'FILE' ? (
                            <a
                              href={att.url}
                              target="_blank"
                              rel="noreferrer"
                              className="flex items-center gap-2.5 py-0.5 hover:underline"
                            >
                              <FileText className="h-5 w-5 shrink-0" />
                              <span className="truncate max-w-[200px]">{att.name}</span>
                              <Download className="h-4 w-4 shrink-0 opacity-80" />
                            </a>
                          ) : (
                            <p className="whitespace-pre-wrap break-words">{m.content}</p>
                          )}
                        </div>

                        <div className="flex items-center gap-2 text-[10px] text-slate-400 px-1">
                          <span>{new Date(m.createdAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}</span>
                          {m.edited && <span>(edited)</span>}
                          {mine && <CheckCheck className={`h-3 w-3 ${m.readBy?.length ? 'text-cyan-400' : 'text-slate-400'}`} />}

                          {!m.deleted && (
                            <div className="hidden group-hover:flex items-center gap-1 ml-1">
                              {QUICK_EMOJIS.slice(0, 3).map((em) => (
                                <button key={em} onClick={() => handleReaction(m.id, em)} className="hover:scale-125 transition">
                                  {em}
                                </button>
                              ))}
                              <button onClick={() => setReplyTo(m)} title="Reply"><Reply className="h-3 w-3" /></button>
                              {mine && (
                                <>
                                  <button onClick={() => { setEditing(m); setComposer(m.content); }} title="Edit"><Edit3 className="h-3 w-3" /></button>
                                  <button onClick={() => handleDelete(m.id)} title="Delete" className="hover:text-rose-400"><Trash2 className="h-3 w-3" /></button>
                                </>
                              )}
                            </div>
                          )}
                        </div>

                        {Object.keys(m.reactions || {}).length > 0 && (
                          <div className="flex gap-1 flex-wrap">
                            {Object.entries(m.reactions).map(([emoji, count]) => (
                              <button
                                key={emoji}
                                onClick={() => handleReaction(m.id, emoji)}
                                className="px-2 py-0.5 rounded-full text-xs bg-slate-200 dark:bg-white/10 hover:bg-indigo-500/20"
                              >
                                {emoji} {count}
                              </button>
                            ))}
                          </div>
                        )}
                      </div>
                    </motion.div>
                  );
                })}
              </AnimatePresence>
              {typingUser && (
                <div className="flex items-center gap-2 text-xs text-teal-300 px-2">
                  <div className="flex items-center gap-1 rounded-full bg-teal-500/15 border border-teal-500/25 px-3 py-1.5">
                    <span className="h-1.5 w-1.5 rounded-full bg-teal-400 typing-dot" />
                    <span className="h-1.5 w-1.5 rounded-full bg-teal-400 typing-dot" />
                    <span className="h-1.5 w-1.5 rounded-full bg-teal-400 typing-dot" />
                  </div>
                  <span>{typingUser} is typing</span>
                </div>
              )}
              <div ref={bottomRef} />
            </div>

            {uploadPct !== null && (
              <div className="mx-6 mb-2 h-1.5 rounded-full bg-slate-800 overflow-hidden">
                <div className="h-full gradient-brand transition-all" style={{ width: `${uploadPct}%` }} />
              </div>
            )}

            {(replyTo || editing) && (
              <div className="mx-6 mb-2 px-4 py-2 rounded-xl bg-slate-800/80 border border-white/10 text-xs flex items-center justify-between">
                <span className="truncate text-slate-300">
                  {editing ? 'Editing message: ' : `Replying to ${replyTo?.senderName}: `}
                  <em className="opacity-80">{(editing || replyTo)?.content}</em>
                </span>
                <button onClick={() => { setReplyTo(null); setEditing(null); setComposer(''); }}>
                  <X className="h-3.5 w-3.5" />
                </button>
              </div>
            )}

            <form onSubmit={handleSend} className="p-4 border-t border-slate-200 dark:border-white/10 flex items-center gap-2">
              <input
                type="file"
                ref={fileRef}
                className="hidden"
                onChange={(e) => {
                  const f = e.target.files?.[0];
                  if (f) handleFileUpload(f);
                  e.target.value = '';
                }}
              />
              <input
                type="file"
                accept="image/png,image/jpeg,image/webp,image/gif"
                ref={imageRef}
                className="hidden"
                onChange={(e) => {
                  const f = e.target.files?.[0];
                  if (f) handleFileUpload(f);
                  e.target.value = '';
                }}
              />
              <button
                type="button"
                onClick={() => imageRef.current?.click()}
                className="p-2.5 rounded-xl hover:bg-slate-200 dark:hover:bg-white/10 text-slate-400 hover:text-indigo-400"
                title="Send image"
              >
                <ImageIcon className="h-5 w-5" />
              </button>
              <button
                type="button"
                onClick={() => fileRef.current?.click()}
                className="p-2.5 rounded-xl hover:bg-slate-200 dark:hover:bg-white/10 text-slate-400"
                title="Attach file (PDF, TXT, DOCX)"
              >
                <Paperclip className="h-5 w-5" />
              </button>
              <button
                type="button"
                onClick={() => setComposer((c) => c + ' 😊')}
                className="p-2.5 rounded-xl hover:bg-slate-200 dark:hover:bg-white/10 text-slate-400"
                title="Insert emoji"
              >
                <Smile className="h-5 w-5" />
              </button>
              <input
                value={composer}
                onChange={(e) => {
                  setComposer(e.target.value);
                  sendTyping(e.target.value.length > 0);
                }}
                placeholder={activeConv.type === 'AI' ? 'Ask NexChat AI anything...' : 'Write a message...'}
                className="flex-1 rounded-xl border border-slate-200 dark:border-white/10 bg-slate-100 dark:bg-slate-800/70 px-4 py-2.5 text-sm focus:outline-none focus:border-indigo-500"
              />
              <button
                type="submit"
                className="p-2.5 rounded-xl gradient-brand text-white shadow-lg shadow-indigo-500/20 hover:opacity-95"
              >
                <Send className="h-5 w-5" />
              </button>
            </form>
          </>
        ) : (
          <div className="flex-1 flex flex-col items-center justify-center text-center p-8">
            <div className="h-16 w-16 rounded-2xl gradient-brand flex items-center justify-center mb-4 shadow-xl">
              <Sparkles className="h-8 w-8 text-white" />
            </div>
            <h2 className="text-2xl font-bold mb-2">Welcome to NexChat AI</h2>
            <p className="text-slate-400 max-w-sm text-sm mb-6">
              Select a conversation from the sidebar, start a secure 1:1 or group chat, or launch a live AI Assistant thread.
            </p>
            <button onClick={createAiChat} className="rounded-xl gradient-brand px-5 py-2.5 text-sm font-semibold text-white">
              Start AI Chat
            </button>
          </div>
        )}
      </section>

      {showNewModal && (
        <div className="fixed inset-0 bg-black/60 glass flex items-center justify-center z-50 p-4">
          <div className="w-full max-w-md rounded-2xl border border-white/10 bg-slate-900 p-6 shadow-2xl space-y-4">
            <div className="flex items-center justify-between">
              <h3 className="font-bold text-lg">{showNewModal === 'direct' ? 'New Direct Chat' : 'Create Group'}</h3>
              <button onClick={() => setShowNewModal(null)}><X className="h-5 w-5 text-slate-400" /></button>
            </div>
            {showNewModal === 'group' && (
              <input
                value={groupTitle}
                onChange={(e) => setGroupTitle(e.target.value)}
                placeholder="Group name"
                className="w-full rounded-xl border border-white/10 bg-slate-800 px-3 py-2 text-sm"
              />
            )}
            <input
              value={userQuery}
              onChange={(e) => searchUsers(e.target.value)}
              placeholder="Search users by name or email..."
              className="w-full rounded-xl border border-white/10 bg-slate-800 px-3 py-2 text-sm"
            />
            <div className="max-h-56 overflow-y-auto space-y-1.5">
              {foundUsers.map((u) => {
                const checked = selectedGroupIds.includes(u.id);
                return (
                  <button
                    key={u.id}
                    onClick={() =>
                      showNewModal === 'direct'
                        ? createDirect(u.id)
                        : setSelectedGroupIds((prev) =>
                            checked ? prev.filter((id) => id !== u.id) : [...prev, u.id]
                          )
                    }
                    className={`w-full flex items-center gap-3 p-2.5 rounded-xl text-left ${
                      checked ? 'bg-indigo-600/25 border border-indigo-500/40' : 'hover:bg-white/5'
                    }`}
                  >
                    <Avatar name={u.displayName} size="sm" online={u.online} />
                    <div className="min-w-0">
                      <p className="text-sm font-medium truncate">{u.displayName}</p>
                      <p className="text-xs text-slate-400 truncate">@{u.username}</p>
                    </div>
                  </button>
                );
              })}
            </div>
            {showNewModal === 'group' && (
              <button
                onClick={createGroup}
                disabled={!groupTitle.trim() || selectedGroupIds.length === 0}
                className="w-full rounded-xl gradient-brand py-2.5 text-sm font-semibold text-white disabled:opacity-50"
              >
                Create Group ({selectedGroupIds.length})
              </button>
            )}
          </div>
        </div>
      )}
      {previewImage && (
        <div
          onClick={() => setPreviewImage(null)}
          className="fixed inset-0 z-50 bg-black/85 glass flex items-center justify-center p-6 cursor-zoom-out"
        >
          <button
            onClick={() => setPreviewImage(null)}
            className="absolute top-5 right-5 p-2 rounded-full bg-white/10 text-white hover:bg-white/20"
          >
            <X className="h-5 w-5" />
          </button>
          <img
            src={previewImage}
            alt="Preview"
            className="max-h-[90vh] max-w-[90vw] rounded-2xl shadow-2xl object-contain"
          />
        </div>
      )}
      {activeCall && (
        <CallModal
          call={activeCall}
          sendSignal={sendSignal}
          registerSignalHandler={(h) => {
            signalHandlerRef.current = h;
          }}
          bufferedSignals={bufferedSignals}
          onClearBufferedSignals={(cid) => {
            setBufferedSignals((prev) => prev.filter((s) => s.callId !== cid));
          }}
          onClose={() => {
            setActiveCall(null);
            setBufferedSignals([]);
          }}
        />
      )}
    </div>
  );
};
