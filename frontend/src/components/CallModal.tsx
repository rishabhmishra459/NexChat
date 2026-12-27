import React, { useEffect, useRef, useState } from 'react';
import { Mic, MicOff, Phone, PhoneOff, Video, VideoOff } from 'lucide-react';
import { Avatar } from './Avatar';
import { api } from '../services/api';

export interface ActiveCallSession {
  callId: string;
  conversationId: string;
  peerId: string;
  peerName: string;
  callType: 'VOICE' | 'VIDEO';
  direction: 'outgoing' | 'incoming';
  status: 'RINGING' | 'CONNECTING' | 'CONNECTED' | 'ENDED' | 'REJECTED';
}

interface CallModalProps {
  call: ActiveCallSession;
  sendSignal: (callId: string, toUserId: string, signalType: string, payload: unknown) => void;
  incomingSignal: { callId: string; fromUserId: string; signalType: string; payload: any } | null;
  onClose: () => void;
}

export const CallModal: React.FC<CallModalProps> = ({ call, sendSignal, incomingSignal, onClose }) => {
  const localVideoRef = useRef<HTMLVideoElement | null>(null);
  const remoteVideoRef = useRef<HTMLVideoElement | null>(null);
  const pcRef = useRef<RTCPeerConnection | null>(null);
  const localStreamRef = useRef<MediaStream | null>(null);

  const [status, setStatus] = useState(call.status);
  const [micOn, setMicOn] = useState(true);
  const [camOn, setCamOn] = useState(call.callType === 'VIDEO');
  const [elapsed, setElapsed] = useState(0);
  const [error, setError] = useState('');

  useEffect(() => {
    setStatus(call.status);
  }, [call.status]);

  useEffect(() => {
    if (status !== 'CONNECTED') return;
    const t = setInterval(() => setElapsed((s) => s + 1), 1000);
    return () => clearInterval(t);
  }, [status]);

  const cleanupMedia = () => {
    localStreamRef.current?.getTracks().forEach((tr) => tr.stop());
    localStreamRef.current = null;
    pcRef.current?.close();
    pcRef.current = null;
  };

  useEffect(() => () => cleanupMedia(), []);

  const createPeerConnection = async () => {
    let iceServers: RTCIceServer[] = [{ urls: 'stun:stun.l.google.com:19302' }];
    try {
      const { data } = await api.get<{ iceServers: RTCIceServer[] }>('/calls/ice-servers');
      if (data.iceServers?.length) iceServers = data.iceServers;
    } catch {
      // fallback to default STUN
    }

    const pc = new RTCPeerConnection({ iceServers });
    pc.onicecandidate = (e) => {
      if (e.candidate) {
        sendSignal(call.callId, call.peerId, 'ICE_CANDIDATE', e.candidate.toJSON());
      }
    };
    pc.ontrack = (e) => {
      if (remoteVideoRef.current && e.streams[0]) {
        remoteVideoRef.current.srcObject = e.streams[0];
        setStatus('CONNECTED');
      }
    };
    pc.onconnectionstatechange = () => {
      if (pc.connectionState === 'connected') setStatus('CONNECTED');
      if (pc.connectionState === 'failed' || pc.connectionState === 'closed') {
        setError('Peer connection ended or failed (check STUN/TURN configuration).');
      }
    };

    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        audio: true,
        video: call.callType === 'VIDEO',
      });
      localStreamRef.current = stream;
      stream.getTracks().forEach((track) => pc.addTrack(track, stream));
      if (localVideoRef.current) localVideoRef.current.srcObject = stream;
    } catch {
      setError('Camera/microphone permission denied or unavailable.');
    }

    pcRef.current = pc;
    return pc;
  };

  // Start WebRTC offer when outgoing call starts
  useEffect(() => {
    if (call.direction === 'outgoing' && status === 'RINGING' && !pcRef.current) {
      createPeerConnection().then(async (pc) => {
        const offer = await pc.createOffer();
        await pc.setLocalDescription(offer);
        sendSignal(call.callId, call.peerId, 'OFFER', offer);
      });
    }
  }, [call.callId, call.direction]);

  // Handle incoming SDP / ICE signals
  useEffect(() => {
    if (!incomingSignal || incomingSignal.callId !== call.callId) return;
    (async () => {
      try {
        if (!pcRef.current && incomingSignal.signalType === 'OFFER') {
          await createPeerConnection();
        }
        const pc = pcRef.current;
        if (!pc) return;
        if (incomingSignal.signalType === 'OFFER') {
          await pc.setRemoteDescription(new RTCSessionDescription(incomingSignal.payload));
          if (status === 'CONNECTING' || status === 'CONNECTED') {
            const answer = await pc.createAnswer();
            await pc.setLocalDescription(answer);
            sendSignal(call.callId, call.peerId, 'ANSWER', answer);
          }
        } else if (incomingSignal.signalType === 'ANSWER') {
          await pc.setRemoteDescription(new RTCSessionDescription(incomingSignal.payload));
          setStatus('CONNECTED');
        } else if (incomingSignal.signalType === 'ICE_CANDIDATE' && incomingSignal.payload) {
          await pc.addIceCandidate(new RTCIceCandidate(incomingSignal.payload));
        }
      } catch {
        // ignore transient negotiation errors
      }
    })();
  }, [incomingSignal]);

  const handleAccept = async () => {
    setStatus('CONNECTING');
    await api.patch(`/calls/${call.callId}/status?status=ACCEPTED`).catch(() => {});
    const pc = pcRef.current || (await createPeerConnection());
    if (pc.remoteDescription && pc.remoteDescription.type === 'offer') {
      const answer = await pc.createAnswer();
      await pc.setLocalDescription(answer);
      sendSignal(call.callId, call.peerId, 'ANSWER', answer);
      setStatus('CONNECTED');
    }
  };

  const handleReject = async () => {
    await api.patch(`/calls/${call.callId}/status?status=REJECTED`).catch(() => {});
    cleanupMedia();
    onClose();
  };

  const handleHangup = async () => {
    await api.patch(`/calls/${call.callId}/status?status=ENDED`).catch(() => {});
    cleanupMedia();
    onClose();
  };

  const toggleMic = () => {
    localStreamRef.current?.getAudioTracks().forEach((t) => (t.enabled = !micOn));
    setMicOn((v) => !v);
  };

  const toggleCam = () => {
    localStreamRef.current?.getVideoTracks().forEach((t) => (t.enabled = !camOn));
    setCamOn((v) => !v);
  };

  const fmt = `${String(Math.floor(elapsed / 60)).padStart(2, '0')}:${String(elapsed % 60).padStart(2, '0')}`;

  return (
    <div className="fixed inset-0 z-50 bg-slate-950/90 glass flex items-center justify-center p-4">
      <div className="w-full max-w-2xl rounded-3xl border border-white/10 bg-slate-900 shadow-2xl overflow-hidden flex flex-col">
        <div className="relative h-80 bg-slate-950 flex flex-col items-center justify-center">
          <video
            ref={remoteVideoRef}
            autoPlay
            playsInline
            className={`absolute inset-0 h-full w-full object-cover ${call.callType === 'VIDEO' && status === 'CONNECTED' ? 'opacity-100' : 'opacity-0'}`}
          />
          {!(call.callType === 'VIDEO' && status === 'CONNECTED') && (
            <div className="relative z-10 flex flex-col items-center gap-3 text-center">
              <Avatar name={call.peerName} size="lg" online />
              <h2 className="text-xl font-bold text-white">{call.peerName}</h2>
              <p className="text-sm text-indigo-300">
                {call.callType === 'VIDEO' ? 'Video Call' : 'Voice Call'} ·{' '}
                {status === 'CONNECTED' ? fmt : status === 'RINGING' ? (call.direction === 'incoming' ? 'Incoming call...' : 'Ringing...') : 'Connecting...'}
              </p>
            </div>
          )}

          {call.callType === 'VIDEO' && (
            <video
              ref={localVideoRef}
              autoPlay
              muted
              playsInline
              className="absolute bottom-4 right-4 h-28 w-40 rounded-xl object-cover border border-white/20 shadow-xl bg-slate-800"
            />
          )}
        </div>

        {error && (
          <div className="mx-6 mt-3 rounded-xl border border-amber-500/30 bg-amber-500/10 px-4 py-2 text-xs text-amber-200">
            {error}
          </div>
        )}

        <div className="p-5 flex items-center justify-center gap-4">
          {call.direction === 'incoming' && status === 'RINGING' ? (
            <>
              <button onClick={handleReject} className="h-14 w-14 rounded-full bg-rose-600 hover:bg-rose-500 text-white flex items-center justify-center shadow-lg" title="Reject">
                <PhoneOff className="h-6 w-6" />
              </button>
              <button onClick={handleAccept} className="h-14 w-14 rounded-full bg-emerald-600 hover:bg-emerald-500 text-white flex items-center justify-center shadow-lg" title="Accept">
                <Phone className="h-6 w-6" />
              </button>
            </>
          ) : (
            <>
              <button onClick={toggleMic} className={`h-12 w-12 rounded-full flex items-center justify-center ${micOn ? 'bg-slate-800 text-white' : 'bg-rose-500/20 text-rose-400'}`} title="Toggle Microphone">
                {micOn ? <Mic className="h-5 w-5" /> : <MicOff className="h-5 w-5" />}
              </button>
              {call.callType === 'VIDEO' && (
                <button onClick={toggleCam} className={`h-12 w-12 rounded-full flex items-center justify-center ${camOn ? 'bg-slate-800 text-white' : 'bg-rose-500/20 text-rose-400'}`} title="Toggle Camera">
                  {camOn ? <Video className="h-5 w-5" /> : <VideoOff className="h-5 w-5" />}
                </button>
              )}
              <button onClick={handleHangup} className="h-14 w-14 rounded-full bg-rose-600 hover:bg-rose-500 text-white flex items-center justify-center shadow-lg" title="End Call">
                <PhoneOff className="h-6 w-6" />
              </button>
            </>
          )}
        </div>
      </div>
    </div>
  );
};
