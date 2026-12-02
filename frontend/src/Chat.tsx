import { Alert, Button, Empty, Input, Select, Skeleton, message } from 'antd';
import { MessageSquare, Phone, Send, Video } from 'lucide-react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { api, download, errorText, read } from './api';
import { useAuth } from './auth';
import { useStomp } from './realtime';
import { useInternalCalls } from './Calls';
import { display } from './record-data';

type Room = { id: number; name?: string; roomType: string; unreadCount: number };
type Member = { id: number; name: string };
type Message = { id: number; senderId: number; body?: string; fileId?: number; createdAt: string };

export function Chat() {
  const { user } = useAuth();
  const calls = useInternalCalls();
  const canSend = user?.permissions.includes('CHAT_CREATE');
  const [roomId, setRoomId] = useState<number>();
  const [body, setBody] = useState('');
  const [directUser, setDirectUser] = useState<number>();
  const [notice, context] = message.useMessage();
  const cache = useQueryClient();
  const lastRead = useRef(new Map<number, number>());
  const end = useRef<HTMLDivElement>(null);
  const rooms = useQuery({ queryKey: ['chat', 'rooms'], queryFn: () => read<Room[]>('/chat/rooms') });
  const colleagues = useQuery({ queryKey: ['chat', 'colleagues'], enabled: !!canSend, queryFn: () => read<{ id: number; name: string }[]>('/users/assignable') });
  const active = rooms.data?.find((room) => room.id === roomId) ?? rooms.data?.[0];
  const path = active ? '/chat/rooms/' + active.id : '';
  const members = useQuery({ queryKey: ['chat-members', active?.id], enabled: !!active, queryFn: () => read<Member[]>(path + '/members') });
  const messages = useQuery({ queryKey: ['chat', 'messages', active?.id], enabled: !!active, queryFn: () => read<Message[]>(path + '/messages'), refetchInterval: 30000 });
  const items = [...(messages.data ?? [])].sort((left, right) => left.id - right.id);
  const newest = items.at(-1)?.id;
  const participant = active?.roomType === 'DIRECT' ? members.data?.find((member) => member.id !== user?.id) : undefined;

  useEffect(() => {
    if (!active || newest == null || lastRead.current.get(active.id) === newest) return;
    const id = active.id;
    lastRead.current.set(id, newest);
    end.current?.scrollIntoView({ block: 'nearest' });
    api.post(path + '/messages/' + newest + '/read').then(() => cache.invalidateQueries({ queryKey: ['chat', 'rooms'] }))
      .catch(() => lastRead.current.delete(id));
  }, [active, newest, path, cache]);

  useStomp('/user/queue/chat', true, () => { void cache.invalidateQueries({ queryKey: ['chat'] }); });

  const send = useMutation({
    mutationFn: (value: string) => api.post(path + '/messages', { type: 'TEXT', body: value, clientMsgId: crypto.randomUUID() }),
    onSuccess: () => { setBody(''); void cache.invalidateQueries({ queryKey: ['chat'] }); },
  });
  const createRoom = useMutation({
    mutationFn: (type: 'team' | 'direct') => api.post<Room>(type === 'team' ? '/chat/rooms/team' : '/chat/rooms/direct/' + directUser),
    onSuccess: ({ data }) => { setRoomId(data.id); void rooms.refetch(); },
  });

  return <>
    {context}
    <header className="page-header"><div><h1>Team chat</h1><p className="muted">Staff conversations and unread messages</p></div>
      {canSend && <div className="actions"><Button loading={createRoom.isPending} onClick={() => createRoom.mutate('team')}>Open team room</Button></div>}
    </header>
    {createRoom.error && <Alert showIcon type="error" message={errorText(createRoom.error)} />}
    <div className="chat-grid">
      <section className="panel chat-rooms">
        {canSend && <form className="chat-start" onSubmit={(event) => { event.preventDefault(); if (directUser) createRoom.mutate('direct'); }}>
          <Select aria-label="Choose a colleague" value={directUser} onChange={setDirectUser} showSearch optionFilterProp="label" placeholder="Choose a colleague"
            options={colleagues.data?.filter((row) => row.id !== user?.id).map((row) => ({ value: row.id, label: row.name }))} />
          <Button htmlType="submit" aria-label="Open direct room" disabled={!directUser || createRoom.isPending} icon={<MessageSquare size={16} />} />
        </form>}
        {rooms.isLoading ? <Skeleton active /> : rooms.error ? <Alert showIcon type="error" message={errorText(rooms.error)} /> :
          rooms.data?.map((room) => <button key={room.id} className={'room-item' + (room.id === active?.id ? ' selected' : '')} onClick={() => setRoomId(room.id)}>
            <MessageSquare size={16} /><span>{room.name ?? (room.roomType === 'DIRECT' ? 'Direct message' : 'Room') + ' #' + room.id}</span>{room.unreadCount > 0 && <strong>{room.unreadCount}</strong>}
          </button>)}
      </section>
      <section className="panel chat-conversation">
        {!active ? <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Choose a conversation" /> : <>
          <div className="panel-heading">
            <h2>{active.name ?? participant?.name ?? 'Conversation'}</h2>
            {participant && calls.available && <div className="actions">
              <Button aria-label="Start voice call" icon={<Phone size={16} />} onClick={() => void calls.outgoing(active.id, participant.id, 'VOICE')} />
              <Button aria-label="Start video call" icon={<Video size={16} />} onClick={() => void calls.outgoing(active.id, participant.id, 'VIDEO')} />
            </div>}
          </div>
          <div className="chat-messages" aria-label="Messages" role="log">
            {messages.isLoading ? <Skeleton active /> : messages.error ? <Alert showIcon type="error" message={errorText(messages.error)} /> :
              items.map((item) => <div className={'chat-bubble' + (item.senderId === user?.id ? ' own' : '')} key={item.id}>
                <small>{members.data?.find((member) => member.id === item.senderId)?.name ?? 'Team member'} · {display(item.createdAt)}</small>
                {item.body && <p>{item.body}</p>}
                {item.fileId != null && <Button type="link" onClick={() => void download(path + '/messages/' + item.id + '/attachment', 'attachment').catch((error) => notice.error(errorText(error)))}>Download attachment</Button>}
              </div>)}
            <div ref={end} />
          </div>
          {send.error && <Alert showIcon type="error" message={errorText(send.error)} />}
          {canSend && <form className="chat-start" onSubmit={(event) => { event.preventDefault(); if (body.trim() && !send.isPending) send.mutate(body.trim()); }}>
            <Input value={body} onChange={(event) => setBody(event.target.value)} maxLength={10000} placeholder="Write a message" aria-label="Message" />
            <Button type="primary" htmlType="submit" aria-label="Send message" loading={send.isPending} disabled={!body.trim()} icon={<Send size={17} />} />
          </form>}
        </>}
      </section>
    </div>
  </>;
}
