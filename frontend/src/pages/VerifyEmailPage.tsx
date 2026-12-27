import React, { useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { CheckCircle2, XCircle, Loader2 } from 'lucide-react';
import { api } from '../services/api';

export const VerifyEmailPage: React.FC = () => {
  const [params] = useSearchParams();
  const [status, setStatus] = useState<'loading' | 'success' | 'error'>('loading');

  useEffect(() => {
    const token = params.get('token');
    if (!token) {
      setStatus('error');
      return;
    }
    api
      .post('/auth/verify-email', { token })
      .then(() => setStatus('success'))
      .catch(() => setStatus('error'));
  }, [params]);

  return (
    <div className="min-h-screen flex items-center justify-center bg-slate-950 px-4">
      <div className="w-full max-w-md rounded-2xl border border-white/10 bg-slate-900/80 glass p-8 text-center shadow-2xl">
        {status === 'loading' && (
          <>
            <Loader2 className="h-10 w-10 text-indigo-400 animate-spin mx-auto mb-4" />
            <h1 className="text-xl font-bold text-white">Verifying email...</h1>
          </>
        )}
        {status === 'success' && (
          <>
            <CheckCircle2 className="h-12 w-12 text-emerald-400 mx-auto mb-4" />
            <h1 className="text-xl font-bold text-white mb-2">Email verified</h1>
            <p className="text-sm text-slate-400 mb-6">Your NexChat AI account is now verified.</p>
            <Link to="/chat" className="inline-block rounded-xl gradient-brand px-6 py-2.5 text-sm font-semibold text-white">
              Open NexChat AI
            </Link>
          </>
        )}
        {status === 'error' && (
          <>
            <XCircle className="h-12 w-12 text-rose-400 mx-auto mb-4" />
            <h1 className="text-xl font-bold text-white mb-2">Verification failed</h1>
            <p className="text-sm text-slate-400 mb-6">This link is invalid or has already been used.</p>
            <Link to="/login" className="text-indigo-400 hover:text-indigo-300 text-sm font-medium">
              Return to sign in
            </Link>
          </>
        )}
      </div>
    </div>
  );
};
