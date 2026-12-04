import { Alert, Button, Empty, Input, Modal, Select, Skeleton, Tag } from 'antd';
import { useMutation, useQueries, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { api, errorText, read } from './api';
import { useAuth } from './auth';
import { display } from './record-data';

type Stage = { id: number; name: string; stageType: string; requiresReason?: boolean; totalValue?: number };
type Item = { id: number; name: string; secondary?: string; value?: number };
type Column = { stage: Stage; cards: Item[]; total: number; loading?: boolean; error?: unknown; more?: () => void };

function Kanban({ title, columns, editable, filters, move, error }: {
  title: string;
  columns: Column[];
  editable: boolean;
  filters?: React.ReactNode;
  move: (item: Item, stage: Stage, reason?: string) => Promise<void>;
  error?: unknown;
}) {
  const [pending, setPending] = useState<{ item: Item; stage: Stage }>();
  const [reason, setReason] = useState('');
  const [dragging, setDragging] = useState<number>();
  const [hover, setHover] = useState<number>();
  const save = useMutation({
    mutationFn: () => {
      if (!pending) throw new Error('Choose a destination stage');
      return move(pending.item, pending.stage, reason.trim() || undefined);
    },
    onSuccess: () => setPending(undefined),
  });
  function pick(item: Item, stage?: Stage) {
    if (!stage || !editable) return;
    save.reset();
    setReason('');
    setPending({ item, stage });
  }
  return <>
    <header className="page-header"><h1>{title}</h1><div className="actions">{filters}</div></header>
    {!!error && <Alert showIcon type="error" message={errorText(error)} />}
    <div className="kanban" aria-label={title}>
      {columns.map(({ stage, cards, total, loading, error: columnError, more }) => <section
        className={'kanban-column' + (hover === stage.id ? ' drag-target' : '')} key={stage.id}
        onDragOver={(event) => { if (dragging && editable) { event.preventDefault(); setHover(stage.id); } }}
        onDragLeave={() => setHover((active) => active === stage.id ? undefined : active)}
        onDrop={(event) => {
          event.preventDefault();
          setHover(undefined);
          setDragging(undefined);
          const from = columns.find((column) => column.cards.some((card) => card.id === dragging));
          const item = from?.cards.find((card) => card.id === dragging);
          if (item && from?.stage.id !== stage.id) pick(item, stage);
        }}>
        <div className="kanban-heading"><h2>{stage.name}</h2><Tag>{total}</Tag>
          {stage.totalValue != null && <span className="muted">{display(stage.totalValue, 'total')}</span>}</div>
        {columnError ? <Alert showIcon type="error" message={errorText(columnError)} /> :
          loading && !cards.length ? <Skeleton active avatar={false} paragraph={{ rows: 2 }} /> :
            cards.length ? cards.map((item) => <article className="panel kanban-card" key={item.id} draggable={editable}
              onDragStart={(event) => { setDragging(item.id); event.dataTransfer.setData('text/plain', String(item.id)); }}
              onDragEnd={() => { setDragging(undefined); setHover(undefined); }}>
              <strong>{item.name}</strong>
              {item.secondary && <p className="muted">{item.secondary}</p>}
              {item.value != null && <p>{display(item.value, 'value')}</p>}
              {editable && <Select aria-label={'Move ' + item.name} size="small" placeholder="Move to" value={undefined}
                onChange={(id) => pick(item, columns.find((column) => column.stage.id === id)?.stage)}
                options={columns.filter((column) => column.stage.id !== stage.id).map(({ stage: target }) => ({ value: target.id, label: target.name }))} />}
            </article>) : <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="No records" />}
        {more && <Button onClick={more} loading={loading}>Show more</Button>}
      </section>)}
    </div>
    <Modal title="Move to another stage" open={!!pending} onCancel={() => setPending(undefined)} onOk={() => save.mutate()}
      okText="Move" confirmLoading={save.isPending} okButtonProps={{ disabled: pending?.stage.requiresReason && !reason.trim() }}>
      {save.error && <Alert showIcon type="error" message={errorText(save.error)} />}
      <div className="import-panel">
        <p>{pending?.item.name} → <strong>{pending?.stage.name}</strong></p>
        <label htmlFor="stage-reason">{pending?.stage.requiresReason ? 'Reason required' : 'Optional note'}</label>
        <Input.TextArea id="stage-reason" value={reason} maxLength={200} onChange={(event) => setReason(event.target.value)} />
      </div>
    </Modal>
  </>;
}

export function LeadBoard() {
  const { user } = useAuth();
  const cache = useQueryClient();
  const [search, setSearch] = useState('');
  const [sizes, setSizes] = useState<Record<number, number>>({});
  const statuses = useQuery({ queryKey: ['lead-boarding-statuses'], queryFn: () => read<Stage[]>('/lead-settings/statuses', { activeOnly: true }) });
  const lists = useQueries({ queries: (statuses.data ?? []).map((stage) => ({
    queryKey: ['lead-board', stage.id, search, sizes[stage.id]],
    queryFn: () => read<{ content: { id: number; name: string; phone: string }[]; totalElements: number }>(
      '/leads', { query: search || undefined, statusIds: stage.id, size: sizes[stage.id] ?? 10 }),
  })) });
  const columns = (statuses.data ?? []).map((stage, index) => {
    const current = lists[index];
    const size = sizes[stage.id] ?? 10;
    const total = current.data?.totalElements ?? 0;
    return { stage, cards: current.data?.content.map(({ id, name, phone }) => ({ id, name, secondary: phone })) ?? [],
      total, loading: current.isFetching, error: current.error,
      more: total > size && size < 100 ? () => setSizes((previous) => ({ ...previous, [stage.id]: size + 10 })) : undefined };
  });
  return <Kanban title="Lead board" columns={columns} error={statuses.error} editable={!!user?.permissions.includes('LEAD_EDIT')}
    filters={<Input.Search aria-label="Find a lead" placeholder="Find a lead" allowClear onSearch={(value) => { setSearch(value.trim()); setSizes({}); }} />}
    move={async (item, stage, reason) => {
      await api.patch('/leads/' + item.id + '/status', { statusId: stage.id, reason });
      await cache.invalidateQueries({ queryKey: ['lead-board'] });
      await cache.invalidateQueries({ queryKey: ['resource', 'leads'] });
    }} />;
}

export function SalesBoard() {
  const { user } = useAuth();
  const cache = useQueryClient();
  const [pipelineId, setPipelineId] = useState<number>();
  const pipelines = useQuery({ queryKey: ['pipelines'], queryFn: () => read<{ id: number; name: string; defaultPipeline: boolean }[]>('/pipelines') });
  const selected = pipelineId ?? pipelines.data?.find((pipeline) => pipeline.defaultPipeline)?.id;
  const board = useQuery({ queryKey: ['sales-board', selected], queryFn: () =>
    read<{ stage: Stage; deals: { id: number; title: string; customerName?: string; value: number }[] }[]>('/pipelines/board', { pipelineId: selected }) });
  const columns = board.data?.map(({ stage, deals }) => ({
    stage: { ...stage, requiresReason: stage.stageType === 'LOST' },
    cards: deals.map((deal) => ({ id: deal.id, name: deal.title, secondary: deal.customerName, value: deal.value })), total: deals.length,
  })) ?? [];
  return <Kanban title="Sales pipeline" columns={columns} error={pipelines.error ?? board.error}
    editable={!!user?.permissions.includes('DEAL_CHANGE_STAGE')}
    filters={<Select aria-label="Pipeline" value={selected} onChange={setPipelineId} placeholder="Default pipeline" style={{ minWidth: 180 }}
      options={pipelines.data?.map((pipeline) => ({ value: pipeline.id, label: pipeline.name }))} />}
    move={async (item, stage, reason) => {
      await api.patch('/deals/' + item.id + '/stage', { stageId: stage.id, note: reason });
      await cache.invalidateQueries({ queryKey: ['sales-board'] });
      await cache.invalidateQueries({ queryKey: ['resource', 'deals'] });
    }} />;
}
