import { Alert, Button, Input, Modal } from 'antd';
import { useMutation } from '@tanstack/react-query';
import { useState } from 'react';
import { api, errorText } from './api';

type Result = { succeeded: number[]; failed: { id: number; code: string; message: string }[] };
type Action = 'ACTIVE' | 'INACTIVE' | 'APPROVE' | 'REJECT';
const labels: Record<Action, string> = { ACTIVE: 'Activate', INACTIVE: 'Deactivate', APPROVE: 'Approve', REJECT: 'Reject' };

export function BulkActions({ target, ids, refresh }: { target: 'users' | 'leave'; ids: number[]; refresh: () => void }) {
  const [action, setAction] = useState<Action>();
  const [comment, setComment] = useState('');
  const mutation = useMutation({
    mutationFn: () => target === 'users'
      ? api.patch<Result>('/users/bulk/status', { ids, status: action, reason: comment || undefined })
      : api.patch<Result>('/leaves/bulk/decision', { ids, action, comment: comment || undefined }),
    onSuccess: refresh,
  });
  const result = mutation.data?.data;
  function open(value: Action) {
    mutation.reset();
    setComment('');
    setAction(value);
  }
  const actions: Action[] = target === 'users' ? ['ACTIVE', 'INACTIVE'] : ['APPROVE', 'REJECT'];
  return <>
    {!!ids.length && <div className="actions bulk-tools">
      <span>{ids.length} selected</span>
      {actions.map((value) => <Button key={value} danger={value === 'INACTIVE' || value === 'REJECT'} disabled={ids.length > 50} onClick={() => open(value)}>{labels[value]}</Button>)}
      {ids.length > 50 && <span className="muted">Select up to 50 records per action.</span>}
    </div>}
    <Modal title={action && (result ? 'Action results' : labels[action] + ' selected records')} open={!!action}
      onCancel={() => setAction(undefined)} onOk={() => result ? setAction(undefined) : mutation.mutate()}
      confirmLoading={mutation.isPending} okText={result ? 'Done' : action && labels[action]}
      okButtonProps={{ disabled: !result && (!ids.length || (action === 'REJECT' && !comment.trim())) }}>
      {mutation.error && <Alert showIcon type="error" message={errorText(mutation.error)} />}
      {result ? <>
        <p>{result.succeeded.length} updated · {result.failed.length} failed</p>
        {result.failed.length > 0 && <ul>{result.failed.map((failure) => <li key={failure.id}>#{failure.id} · {failure.message}</li>)}</ul>}
      </> : <div className="import-panel">
        <p>Apply this action to {ids.length} selected records?</p>
        <label htmlFor="bulk-comment">{action === 'REJECT' ? 'Comment required' : 'Optional note'}</label>
        <Input.TextArea id="bulk-comment" maxLength={target === 'users' ? 200 : 400} value={comment} onChange={(event) => setComment(event.target.value)} />
      </div>}
    </Modal>
  </>;
}
