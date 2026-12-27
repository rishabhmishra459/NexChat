import React, { useEffect, useState } from 'react';
import { Sparkles, Languages, CheckCheck, Wand2, MessageSquarePlus, FileText, AlertCircle } from 'lucide-react';
import { api } from '../services/api';

type Tool = 'chat' | 'translate' | 'grammar' | 'rewrite' | 'reply' | 'docqa';

export const AiStudioPage: React.FC = () => {
  const [tool, setTool] = useState<Tool>('chat');
  const [input, setInput] = useState('');
  const [extra, setExtra] = useState('Hindi');
  const [output, setOutput] = useState('');
  const [status, setStatus] = useState<{ configured: boolean; usedToday: number; dailyLimit: number } | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    api.get('/ai/status').then((r) => setStatus(r.data)).catch(() => {});
  }, []);

  const runTool = async () => {
    if (!input.trim()) return;
    setLoading(true);
    setError('');
    setOutput('');
    try {
      let res;
      if (tool === 'chat') res = await api.post('/ai/chat', { prompt: input });
      else if (tool === 'translate') res = await api.post('/ai/translate', { text: input, targetLanguage: extra });
      else if (tool === 'grammar') res = await api.post('/ai/grammar', { text: input });
      else if (tool === 'rewrite') res = await api.post('/ai/rewrite', { text: input, tone: extra || 'professional' });
      else if (tool === 'reply') res = await api.post('/ai/reply-suggestions', { text: input });
      else res = await api.post('/ai/doc-qa', { documentText: input, question: extra });
      setOutput(res.data.output);
      api.get('/ai/status').then((r) => setStatus(r.data)).catch(() => {});
    } catch (err: any) {
      setError(err.response?.data?.message || 'AI request failed.');
    } finally {
      setLoading(false);
    }
  };

  const tools = [
    { id: 'chat', label: 'AI Assistant', icon: Sparkles },
    { id: 'translate', label: 'Translate', icon: Languages },
    { id: 'grammar', label: 'Grammar Fix', icon: CheckCheck },
    { id: 'rewrite', label: 'Rewrite', icon: Wand2 },
    { id: 'reply', label: 'Reply Ideas', icon: MessageSquarePlus },
    { id: 'docqa', label: 'Document Q&A', icon: FileText },
  ] as const;

  return (
    <div className="h-full overflow-y-auto p-6 lg:p-10 max-w-5xl mx-auto space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold flex items-center gap-2">
            <Sparkles className="h-6 w-6 text-indigo-400" /> AI Studio
          </h1>
          <p className="text-sm text-slate-400">Powered by Spring AI on the backend. API keys are never exposed to the client.</p>
        </div>
        {status && (
          <div className="rounded-xl border border-white/10 bg-slate-900/70 px-4 py-2 text-xs">
            <span className={status.configured ? 'text-emerald-400' : 'text-amber-400'}>
              {status.configured ? 'Live Provider Connected' : 'Provider Key Missing'}
            </span>
            <span className="mx-2 text-slate-600">|</span>
            <span className="text-slate-300">{status.usedToday} / {status.dailyLimit} used today</span>
          </div>
        )}
      </div>

      {status && !status.configured && (
        <div className="rounded-xl border border-amber-500/30 bg-amber-500/10 p-4 text-sm text-amber-200 flex gap-3">
          <AlertCircle className="h-5 w-5 shrink-0" />
          <span>Set <code>AI_PROVIDER_API_KEY</code> in the backend environment to enable live Spring AI responses. No fake/hardcoded replies are used.</span>
        </div>
      )}

      <div className="flex flex-wrap gap-2">
        {tools.map(({ id, label, icon: Icon }) => (
          <button
            key={id}
            onClick={() => { setTool(id); setOutput(''); setError(''); setExtra(id === 'translate' ? 'Hindi' : id === 'rewrite' ? 'professional' : ''); }}
            className={`inline-flex items-center gap-2 px-4 py-2 rounded-xl text-sm font-medium transition ${
              tool === id ? 'gradient-brand text-white shadow-lg' : 'bg-slate-200 dark:bg-slate-900 border border-white/10 text-slate-400 hover:text-white'
            }`}
          >
            <Icon className="h-4 w-4" /> {label}
          </button>
        ))}
      </div>

      <div className="rounded-2xl border border-white/10 bg-slate-900/70 p-6 space-y-4">
        <textarea
          rows={6}
          value={input}
          onChange={(e) => setInput(e.target.value)}
          placeholder={tool === 'docqa' ? 'Paste document text here...' : 'Enter your text or question...'}
          className="w-full rounded-xl border border-white/10 bg-slate-800/70 p-4 text-sm text-white focus:outline-none focus:border-indigo-500"
        />

        {(tool === 'translate' || tool === 'rewrite' || tool === 'docqa') && (
          <input
            value={extra}
            onChange={(e) => setExtra(e.target.value)}
            placeholder={
              tool === 'translate' ? 'Target language (e.g. Hindi, Spanish, French)'
              : tool === 'rewrite' ? 'Tone (e.g. professional, friendly, concise)'
              : 'Ask a question about the document...'
            }
            className="w-full rounded-xl border border-white/10 bg-slate-800/70 px-4 py-2.5 text-sm text-white focus:outline-none focus:border-indigo-500"
          />
        )}

        <button
          onClick={runTool}
          disabled={loading || !input.trim()}
          className="rounded-xl gradient-brand px-6 py-2.5 text-sm font-semibold text-white disabled:opacity-50"
        >
          {loading ? 'Processing with AI...' : 'Run AI Tool'}
        </button>

        {error && <p className="text-sm text-rose-400">{error}</p>}

        {output && (
          <div className="rounded-xl border border-indigo-500/30 bg-indigo-950/40 p-4 space-y-2">
            <div className="text-[10px] font-semibold uppercase tracking-wider text-cyan-300 flex items-center gap-1">
              <Sparkles className="h-3 w-3" /> Generated by AI
            </div>
            <p className="text-sm text-slate-100 whitespace-pre-wrap">{output}</p>
          </div>
        )}
      </div>
    </div>
  );
};
