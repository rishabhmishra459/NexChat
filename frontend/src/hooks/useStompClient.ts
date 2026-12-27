import { useEffect, useRef } from 'react';
import { Client } from '@stomp/stompjs';
import { useAuthStore } from '../store/authStore';

export function useStompClient(
  conversationId: string | null,
  onMessageEvent: (event: Record<string, unknown>) => void,
  onTypingEvent?: (event: { userId: string; username: string; typing: boolean }) => void,
  onCallEvent?: (event: Record<string, unknown>) => void
) {
  const token = useAuthStore((s) => s.accessToken);
  const userId = useAuthStore((s) => s.user?.id);
  const clientRef = useRef<Client | null>(null);
  const onMessageRef = useRef(onMessageEvent);
  const onTypingRef = useRef(onTypingEvent);
  const onCallRef = useRef(onCallEvent);

  onMessageRef.current = onMessageEvent;
  onTypingRef.current = onTypingEvent;
  onCallRef.current = onCallEvent;

  useEffect(() => {
    if (!token) return;
    const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
    const isRender = window.location.hostname.endsWith('.onrender.com');
    const wsPath =
      import.meta.env.VITE_WS_URL ||
      (isRender ? 'wss://nexchat-78sr.onrender.com/ws' : '/ws');
    const brokerURL = wsPath.startsWith('ws') ? wsPath : `${protocol}//${window.location.host}${wsPath}`;

    const client = new Client({
      brokerURL,
      connectHeaders: { Authorization: `Bearer ${token}` },
      reconnectDelay: 5000,
      onConnect: () => {
        if (conversationId) {
          client.subscribe(`/topic/conversations/${conversationId}`, (frame) => {
            try {
              onMessageRef.current(JSON.parse(frame.body));
            } catch {
              // ignore malformed event
            }
          });
          client.subscribe(`/topic/conversations/${conversationId}/typing`, (frame) => {
            try {
              onTypingRef.current?.(JSON.parse(frame.body));
            } catch {
              // ignore
            }
          });
        }
        if (userId) {
          client.subscribe(`/topic/users/${userId}/calls`, (frame) => {
            try {
              onCallRef.current?.(JSON.parse(frame.body));
            } catch {
              // ignore
            }
          });
        }
      },
    });
    client.activate();
    clientRef.current = client;

    return () => {
      client.deactivate();
      clientRef.current = null;
    };
  }, [token, userId, conversationId]);

  const sendTyping = (typing: boolean) => {
    if (clientRef.current?.connected && conversationId) {
      clientRef.current.publish({
        destination: '/app/chat.typing',
        body: JSON.stringify({ conversationId, typing }),
      });
    }
  };

  const sendSignal = (callId: string, toUserId: string, signalType: string, payload: unknown) => {
    if (clientRef.current?.connected) {
      clientRef.current.publish({
        destination: '/app/calls.signal',
        body: JSON.stringify({ callId, toUserId, signalType, payload }),
      });
    }
  };

  return { sendTyping, sendSignal, clientRef };
}
