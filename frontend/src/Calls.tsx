import { Alert, Button, Modal, Space, message } from 'antd';
import { Camera, CameraOff, Mic, MicOff, MonitorUp, Phone, PhoneOff } from 'lucide-react';
import { createContext, useContext, useEffect, useRef, useState, type ReactNode } from 'react';
import { api, errorText, read } from './api';
import { useAuth } from './auth';
import { useStomp } from './realtime';

type CallType = 'VOICE' | 'VIDEO';
type Call = { id: number; callerId: number; calleeId: number; callType: CallType; status: string };
type Signal = { callId: number; type: string; data: unknown };
type CallControls = { available: boolean; outgoing: (room: number, callee: number, type: CallType) => Promise<void> };
const Calls = createContext<CallControls>({ available: false, outgoing: async () => {} });
export const useInternalCalls = () => useContext(Calls);

function StreamView({ stream, local, video }: { stream?: MediaStream; local?: boolean; video: boolean }) {
  const ref = useRef<HTMLMediaElement>(null);
  useEffect(() => {
    if (ref.current) ref.current.srcObject = stream ?? null;
  }, [stream, video]);
  return video
    ? <video ref={ref as React.RefObject<HTMLVideoElement>} muted={local} playsInline autoPlay aria-label={local ? 'Your video' : 'Participant video'} />
    : <audio ref={ref as React.RefObject<HTMLAudioElement>} muted={local} autoPlay />;
}

export function CallProvider({ children }: { children: ReactNode }) {
  const { user } = useAuth();
  const [call, showCall] = useState<Call>();
  const [local, setLocal] = useState<MediaStream>();
  const [remote, setRemote] = useState<MediaStream>();
  const [muted, setMuted] = useState(false);
  const [cameraOff, setCameraOff] = useState(false);
  const [sharing, setSharing] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, context] = message.useMessage();
  const current = useRef<Call>();
  const peer = useRef<RTCPeerConnection>();
  const media = useRef<MediaStream>();
  const screen = useRef<MediaStream>();
  const connecting = useRef(false);
  const candidates = useRef<RTCIceCandidateInit[]>([]);
  const serial = useRef<Promise<void>>(Promise.resolve());

  function update(value?: Call) {
    current.current = value;
    showCall(value);
  }
  function release() {
    peer.current?.close();
    peer.current = undefined;
    media.current?.getTracks().forEach((track) => track.stop());
    media.current = undefined;
    screen.current?.getTracks().forEach((track) => track.stop());
    screen.current = undefined;
    candidates.current = [];
  }
  function clear() {
    release();
    update();
    setLocal(undefined);
    setRemote(undefined);
    setMuted(false);
    setCameraOff(false);
    setSharing(false);
    setError('');
  }
  useEffect(() => () => release(), []);

  async function capture(type: CallType) {
    if (!navigator.mediaDevices?.getUserMedia) throw new Error('Camera and microphone access require a secure browser connection.');
    const stream = await navigator.mediaDevices.getUserMedia({ audio: true, video: type === 'VIDEO' });
    media.current = stream;
    setLocal(stream);
  }

  async function send(id: number, kind: 'OFFER' | 'ANSWER' | 'ICE', data: RTCSessionDescriptionInit | RTCIceCandidateInit) {
    await api.post('/rtc/calls/' + id + '/signal', { kind, data });
  }

  async function prepare(id: number) {
    if (peer.current) return peer.current;
    const configuration = await read<{ iceServers: RTCIceServer[] }>('/rtc/ice');
    if (current.current?.id !== id || !media.current) throw new Error('The call is no longer active.');
    const connection = new RTCPeerConnection(configuration);
    peer.current = connection;
    const stream = media.current;
    for (const track of stream.getTracks()) connection.addTrack(track, stream);
    connection.ontrack = (event) => setRemote(event.streams[0] ?? new MediaStream([event.track]));
    connection.onicecandidate = (event) => {
      if (event.candidate) void send(id, 'ICE', event.candidate.toJSON()).catch((failure) => setError(errorText(failure)));
    };
    connection.onconnectionstatechange = () => {
      if (connection.connectionState === 'failed') setError('The media connection could not be established.');
    };
    return connection;
  }

  async function receive(signal: Signal) {
    if (!signal || typeof signal.callId !== 'number') return;
    if (signal.type === 'INCOMING') {
      if (!current.current) update(signal.data as Call);
      return;
    }
    const ongoing = current.current;
    if (!ongoing || signal.callId !== ongoing.id) return;
    if (signal.type === 'STATUS') {
      const next = signal.data as Call;
      if (next.status !== 'ANSWERED') { clear(); return; }
      update(next);
      if (next.callerId === user?.id && !peer.current) {
        const connection = await prepare(next.id);
        const offer = await connection.createOffer();
        await connection.setLocalDescription(offer);
        await send(next.id, 'OFFER', offer);
      }
      return;
    }
    if (signal.type === 'ICE') {
      const candidate = signal.data as RTCIceCandidateInit;
      if (!peer.current?.remoteDescription) candidates.current.push(candidate);
      else await peer.current.addIceCandidate(candidate);
      return;
    }
    if (signal.type !== 'OFFER' && signal.type !== 'ANSWER') return;
    const connection = await prepare(ongoing.id);
    await connection.setRemoteDescription(signal.data as RTCSessionDescriptionInit);
    for (const candidate of candidates.current.splice(0)) await connection.addIceCandidate(candidate);
    if (signal.type === 'OFFER') {
      const answer = await connection.createAnswer();
      await connection.setLocalDescription(answer);
      await send(ongoing.id, 'ANSWER', answer);
    }
  }
  const connected = useStomp('/user/queue/signal', !!user?.permissions.includes('RTC_CALL_HISTORY'), (event) => {
    serial.current = serial.current.then(() => receive(event as Signal)).catch((failure) => { setError(errorText(failure)); });
  });

  async function outgoing(roomId: number, calleeId: number, callType: CallType) {
    if (!connected || current.current || connecting.current) return;
    connecting.current = true;
    try {
      await capture(callType);
      const { data } = await api.post<Call>('/rtc/calls', { roomId, calleeId, callType });
      update(data);
    } catch (failure) {
      clear();
      void notice.error(errorText(failure));
    } finally { connecting.current = false; }
  }

  async function action(name: 'ACCEPT' | 'REJECT' | 'END') {
    if (!call || busy) return;
    setBusy(true);
    setError('');
    try {
      if (name === 'ACCEPT') await capture(call.callType);
      const { data } = await api.patch<Call>('/rtc/calls/' + call.id + '/status', { action: name });
      if (name === 'ACCEPT' && current.current?.id === call.id) update(data);
      else clear();
    } catch (failure) {
      if (name === 'ACCEPT') {
        release();
        setLocal(undefined);
      }
      if (name === 'END') {
        clear();
        void notice.error(errorText(failure));
      } else setError(errorText(failure));
    } finally { setBusy(false); }
  }

  async function share() {
    const camera = media.current?.getVideoTracks()[0];
    const sender = peer.current?.getSenders().find((entry) => entry.track?.kind === 'video');
    if (!camera || !sender) return;
    const restore = async () => {
      screen.current?.getTracks().forEach((track) => track.stop());
      screen.current = undefined;
      setSharing(false);
      await sender.replaceTrack(camera);
    };
    try {
      if (sharing) { await restore(); return; }
      const source = await navigator.mediaDevices.getDisplayMedia({ video: true });
      const track = source.getVideoTracks()[0];
      screen.current = source;
      await sender.replaceTrack(track);
      setSharing(true);
      track.onended = () => { void restore().catch((failure) => setError(errorText(failure))); };
    } catch (failure) { setError(errorText(failure)); }
  }

  const incoming = call?.status === 'RINGING' && call.calleeId === user?.id;
  const isVideo = call?.callType === 'VIDEO';
  return <Calls.Provider value={{ available: connected && !call && !!user?.permissions.includes('RTC_CALL_START'), outgoing }}>
    {context}
    {children}
    <Modal open={!!call} title={incoming ? 'Incoming ' + (isVideo ? 'video' : 'voice') + ' call' : isVideo ? 'Video call' : 'Voice call'}
      closable={false} keyboard={false} maskClosable={false} footer={null} width={700}>
      {error && <Alert type="error" showIcon message={error} />}
      {call?.status === 'RINGING' && <p className="call-status">{incoming ? 'A colleague is calling.' : 'Waiting for the other participant…'}</p>}
      {call?.status === 'ANSWERED' && !remote && <p className="call-status">Connecting media…</p>}
      {!incoming && <div className={isVideo ? 'video-grid' : undefined}><StreamView stream={remote} video={isVideo} /><StreamView stream={local} local video={isVideo} /></div>}
      <Space wrap className="call-status">
        {incoming ? <>
          <Button type="primary" loading={busy} onClick={() => void action('ACCEPT')} icon={<Phone size={17} />}>Accept</Button>
          <Button danger disabled={busy} onClick={() => void action('REJECT')} icon={<PhoneOff size={17} />}>Decline</Button>
        </> : <>
          {local && <Button icon={muted ? <MicOff size={17} /> : <Mic size={17} />} onClick={() => {
            local.getAudioTracks().forEach((track) => { track.enabled = muted; });
            setMuted(!muted);
          }}>{muted ? 'Unmute' : 'Mute'}</Button>}
          {local && isVideo && <Button icon={cameraOff ? <CameraOff size={17} /> : <Camera size={17} />} onClick={() => {
            local.getVideoTracks().forEach((track) => { track.enabled = cameraOff; });
            setCameraOff(!cameraOff);
          }}>{cameraOff ? 'Camera on' : 'Camera off'}</Button>}
          {isVideo && remote && <Button icon={<MonitorUp size={17} />} onClick={() => void share()}>{sharing ? 'Stop sharing' : 'Share screen'}</Button>}
          <Button danger type="primary" loading={busy} onClick={() => void action('END')} icon={<PhoneOff size={17} />}>End call</Button>
        </>}
      </Space>
    </Modal>
  </Calls.Provider>;
}
