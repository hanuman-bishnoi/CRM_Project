import { Alert, Button, Card, Modal, Space, Table } from 'antd';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { api, errorText, read } from './api';

type Pair = {
  leftId: number; leftName: string; leftPhone: string; leftEmail?: string;
  rightId: number; rightName: string; rightPhone: string; rightEmail?: string;
};

const pageSize = 25;
type Cursor = { afterLeft: number; afterRight: number };

export function LeadDuplicates() {
  const [cursors, setCursors] = useState<Cursor[]>([{ afterLeft: 0, afterRight: 0 }]);
  const [selected, setSelected] = useState<Pair>();
  const [keep, setKeep] = useState<number>();
  const cache = useQueryClient();
  const cursor = cursors[cursors.length - 1];
  const query = useQuery({ queryKey: ['lead-duplicates', cursor], queryFn: () => read<Pair[]>('/leads/duplicates', { ...cursor, limit: pageSize }) });
  const decision = useMutation({
    mutationFn: (mode: 'merge' | 'keep-both') => {
      if (!selected || !keep) throw new Error('Select a lead to keep');
      return api.post('/leads/duplicates/' + mode, { keepId: keep, otherId: selected.leftId === keep ? selected.rightId : selected.leftId });
    },
    onSuccess: () => {
      setSelected(undefined);
      setKeep(undefined);
      void cache.invalidateQueries({ queryKey: ['lead-duplicates'] });
      void cache.invalidateQueries({ queryKey: ['resource', 'leads'] });
      void cache.invalidateQueries({ queryKey: ['resource', 'my-day'] });
      void cache.invalidateQueries({ queryKey: ['lead-board'] });
    },
  });
  return <>
    <header className="page-header"><div><h1>Review lead duplicates</h1><p className="muted">Compare records with matching phone numbers or email addresses.</p></div></header>
    <section className="panel import-panel">
      {query.error && <Alert showIcon type="error" message={errorText(query.error)} />}
      <Table<Pair> rowKey={(row) => row.leftId + '-' + row.rightId} dataSource={query.data} loading={query.isFetching} pagination={false} scroll={{ x: 'max-content' }}
        columns={[
          { title: 'First lead', render: (_, row) => <><strong>{row.leftName}</strong><div className="muted">{row.leftPhone}</div></> },
          { title: 'Second lead', render: (_, row) => <><strong>{row.rightName}</strong><div className="muted">{row.rightPhone}</div></> },
          { title: 'Action', render: (_, row) => <Button onClick={() => { decision.reset(); setSelected(row); setKeep(row.leftId); }}>Compare</Button> },
        ]} />
      <Space>
        <Button disabled={cursors.length === 1} onClick={() => setCursors((previous) => previous.slice(0, -1))}>Previous</Button>
        <Button disabled={query.data?.length !== pageSize} onClick={() => {
          const last = query.data?.at(-1);
          if (last) setCursors((previous) => [...previous, { afterLeft: last.leftId, afterRight: last.rightId }]);
        }}>Next</Button>
      </Space>
    </section>
    <Modal title="Compare leads" width={680} open={!!selected} onCancel={() => setSelected(undefined)} footer={[
      <Button key="cancel" onClick={() => setSelected(undefined)}>Cancel</Button>,
      <Button key="both" disabled={decision.isPending} onClick={() => decision.mutate('keep-both')}>Keep both</Button>,
      <Button key="merge" type="primary" disabled={!keep} loading={decision.isPending && decision.variables === 'merge'} onClick={() => decision.mutate('merge')}>Merge into selected lead</Button>,
    ]}>
      {decision.error && <Alert showIcon type="error" message={errorText(decision.error)} />}
      {selected && <div className="duplicate-comparison">
        {[{ id: selected.leftId, name: selected.leftName, phone: selected.leftPhone, email: selected.leftEmail },
          { id: selected.rightId, name: selected.rightName, phone: selected.rightPhone, email: selected.rightEmail }].map((lead) => <Card key={lead.id} size="small" title={lead.name}>
          <dl className="record-details"><div><dt>Lead ID</dt><dd>{lead.id}</dd></div><div><dt>Phone</dt><dd>{lead.phone}</dd></div><div><dt>Email</dt><dd>{lead.email ?? '—'}</dd></div></dl>
          <label><input type="radio" name="keep-lead" checked={keep === lead.id} onChange={() => setKeep(lead.id)} /> Keep this lead after merging</label>
        </Card>)}
      </div>}
    </Modal>
  </>;
}
