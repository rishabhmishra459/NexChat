import { useCallback, useEffect, useRef, useState } from 'react';
import { Client, type StompSubscription } from '@stomp/stompjs';
import { useAuthStore } from '../store/authStore';

export function useStompClient(
  conversationId: string | null,
  onMessageEvent: (event: Record<string, unknown>) => void,
  onTypingEvent?: (event: { userId: string; username: string; typing: boolean }) => void,
  onCallEvent?: (event: Record<string, unknown>) => void,
  onUserMessageEvent?: (event: Record<string, unknown>) => void
) {
  const token = useAuthStore((s) => s.accessToken);
  const userId = useAuthStore((s) => s.user?.id);
  const clientRef = useRef<Client | null>(null);
  const convSubRef = useRef<StompSubscription | null>(null);
  const typingSubRef = useRef<StompSubscription | null>(null);
  const activeConvIdRef = useRef<string | null>(conversationId);
  const [connected, setConnected] = useState(false);

  const onMessageRef = useRef(onMessageEvent);
  const onTypingRef = useRef(onTypingEvent);
  const onCallRef = useRef(onCallEvent);
  const onUserMessageRef = useRef(onUserMessageEvent);

  onMessageRef.current = onMessageEvent;
  onTypingRef.current = onTypingEvent;
  onCallRef.current = onCallEvent;
  onUserMessageRef.current = onUserMessageEvent;
  activeConvIdRef.current = conversationId;

  const subscribeToConversation = useCallback((client: Client, cid: string | null) => {
    convSubRef.current?.unsubscribe();
    convSubRef.current = null;
    typingSubRef.current?.unsubscribe();
    typingSubRef.current = null;

    if (!cid || !client.connected) return;

    convSubRef.current = client.subscribe(`/topic/conversations/${cid}`, (frame) => {
      try {
        onMessageRef.current(JSON.parse(frame.body));
      } catch {
        // ignore malformed event
      }
    });

    typingSubRef.current = client.subscribe(`/topic/conversations/${cid}/typing`, (frame) => {
      try {
        onTypingRef.current?.(JSON.parse(frame.body));
      } catch {
        // ignore malformed event
      }
    });
  }, []);

  // Single persistent connection per authenticated user session
  useEffect(() => {
    if (!token || !userId) {
      setConnected(false);
      return;
    }

    const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
    const isRender = window.location.hostname.endsWith('.onrender.com');
    const wsPath =
      import.meta.env.VITE_WS_URL ||
      (isRender ? `${protocol}//${window.location.host}/ws` : '/ws');
    const brokerURL = wsPath.startsWith('ws') ? wsPath : `${protocol}//${window.location.host}${wsPath}`;

    const client = new Client({
      brokerURL,
      connectHeaders: { Authorization: `Bearer ${token}` },
      reconnectDelay: 3000,
      heartbeatIncoming: 10000,
      heartbeatOutgoing: 10000,
      onConnect: () => {
        setConnected(true);
        client.subscribe(`/topic/users/${userId}/calls`, (frame) => {
          try {
            onCallRef.current?.(JSON.parse(frame.body));
          } catch {
            // ignore
          }
        });
        client.subscribe(`/topic/users/${userId}/messages`, (frame) => {
          try {
            onUserMessageRef.current?.(JSON.parse(frame.body));
          } catch {
            // ignore
          }
        });
        subscribeToConversation(client, activeConvIdRef.current);
      },
      onDisconnect: () => setConnected(false),
      onWebSocketClose: () => setConnected(false),
      onStompError: () => setConnected(false),
    });

    client.activate();
    clientRef.current = client;

    return () => {
      convSubRef.current?.unsubscribe();
      typingSubRef.current?.unsubscribe();
      convSubRef.current = null;
      typingSubRef.current = null;
      client.deactivate();
      clientRef.current = null;
      setConnected(false);
    };
  }, [token, userId, subscribeToConversation]);

  // Dynamically switch active conversation subscription without dropping WebSocket
  useEffect(() => {
    const client = clientRef.current;
    if (client?.connected) {
      subscribeToConversation(client, conversationId);
    }
  }, [conversationId, subscribeToConversation]);

  const sendTyping = useCallback((typing: boolean) => {
    const cid = activeConvIdRef.current;
    if (clientRef.current?.connected && cid) {
      clientRef.current.publish({
        destination: '/app/chat.typing',
        body: JSON.stringify({ conversationId: cid, typing }),
      });
    }
  }, []);

  const sendSignal = useCallback((callId: string, toUserId: string, signalType: string, payload: unknown) => {
    if (clientRef.current?.connected) {
      clientRef.current.publish({
        destination: '/app/calls.signal',
        body: JSON.stringify({ callId, toUserId, signalType, payload }),
      });
    }
  }, []);

  return { connected, sendTyping, sendSignal, clientRef };
}
