import { useEffect, useRef, useState } from 'react';
import { accessToken, refreshSession } from './api';

export function useStomp(destination: string, enabled: boolean, onMessage: (message: unknown) => void) {
  const callback = useRef(onMessage);
  callback.current = onMessage;
  const [connected, setConnected] = useState(false);

  useEffect(() => {
    if (!enabled) return;
    let current: WebSocket | undefined;
    let timer: number | undefined;
    let disposed = false;
    const connect = () => {
      const token = accessToken();
      if (!token || disposed) return;
      const socket = new WebSocket((location.protocol === 'https:' ? 'wss://' : 'ws://') + location.host + '/ws/websocket');
      current = socket;
      socket.onopen = () => socket.send('CONNECT\naccept-version:1.2\nhost:' + location.hostname + '\nAuthorization:Bearer ' + token + '\n\n\0');
      let buffer = '';
      socket.onmessage = (event) => {
        if (typeof event.data !== 'string') return;
        const frames = (buffer + event.data).split('\0');
        buffer = frames.pop() ?? '';
        for (const value of frames) {
          const frame = value.trimStart();
          if (frame.startsWith('CONNECTED')) {
            socket.send('SUBSCRIBE\nid:inbox\ndestination:' + destination + '\n\n\0');
            setConnected(true);
          } else if (frame.startsWith('MESSAGE')) {
            const delimiter = frame.indexOf('\n\n');
            if (delimiter < 0) continue;
            try { callback.current(JSON.parse(frame.slice(delimiter + 2))); } catch { /* Ignore an invalid event body. */ }
          }
        }
      };
      socket.onclose = async (event) => {
        if (disposed) return;
        setConnected(false);
        if (event.code === 1008 && token === accessToken()) {
          try { await refreshSession(); } catch { return; }
        }
        if (!disposed) timer = window.setTimeout(connect, 3500);
      };
    };
    connect();
    return () => {
      disposed = true;
      if (timer != null) window.clearTimeout(timer);
      current?.close();
    };
  }, [destination, enabled]);
  return enabled && connected;
}
