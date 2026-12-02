import { Alert, Button, Drawer, Empty, Form, Input, InputNumber, Modal, Select, Table, Tag, message } from 'antd';
import { Download, Plus, Search } from 'lucide-react';
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { api, download, errorText, read } from './api';
import { useAuth } from './auth';
import type { Field, Screen } from './catalog';
import { CallDaySummary, CallLogForm, CallRecording, TemplatePicker } from './Telecaller';
import { CampaignDetails } from './Campaign';
import { AttendanceClock, OrderForm, PrescriptionReview } from './Operations';

import { display, rowsFrom, titleCase, type Collection, type Row } from './record-data';

function FieldInput({ field }: { field: Field }) {
  const options = useQuery({
    queryKey: ['field-options', field.lookup],
    enabled: !!field.lookup,
    queryFn: () => read<Collection>(field.lookup!),
  });
  const labels: { value: number | string; label: string }[] | undefined = field.lookup
    ? rowsFrom(options.data).map((row) => ({ value: row.id as number, label: String(row.name ?? row.title ?? row.label ?? row.id) }))
    : field.options?.map((value) => ({ value, label: titleCase(value) }));
  return <Form.Item name={field.key} label={field.label} rules={field.required ? [{ required: true, message: 'Enter ' + field.label.toLowerCase() + '.' }] : []}
    extra={options.isError ? errorText(options.error) : undefined}>
    {field.lookup || field.options ? <Select options={labels} loading={options.isFetching} showSearch optionFilterProp="label" />
      : field.type === 'long' ? <Input.TextArea rows={3} />
      : field.type === 'number' ? <InputNumber style={{ width: '100%' }} min={0} />
      : <Input type={field.type === 'date' ? 'date' : field.type === 'datetime' ? 'datetime-local' : 'text'} />}
  </Form.Item>;
}

export function Resources({ screen }: { screen: Screen }) {
  const [page, setPage] = useState(1);
  const [search, setSearch] = useState('');
  const [selected, setSelected] = useState<Row>();
  const [open, setOpen] = useState(false);
  const [callLead, setCallLead] = useState<Row | null>();
  const [orderOpen, setOrderOpen] = useState(false);
  const [notice, context] = message.useMessage();
  const { user } = useAuth();
  const cache = useQueryClient();
  const pageSize = 15;
  const queryKey = ['resource', screen.slug, screen.params, page, search];
  const query = useQuery({
    queryKey,
    queryFn: () => read<Collection>(screen.endpoint, {
      ...screen.params,
      page: page - 1,
      size: pageSize,
      ...(screen.searchParam && search ? { [screen.searchParam]: search } : {}),
    }),
    placeholderData: keepPreviousData,
  });
  const save = useMutation({
    mutationFn: (data: Row) => api.post(screen.endpoint, Object.fromEntries(Object.entries(data).filter(([, value]) => value !== '' && value !== undefined).map(([key, value]) =>
      [key, screen.create?.find((field) => field.key === key)?.type === 'datetime' && typeof value === 'string' ? new Date(value).toISOString() : value]))),
    onSuccess: async () => {
      setOpen(false);
      void notice.success('Record created');
      await cache.invalidateQueries({ queryKey: ['resource', screen.slug] });
    },
  });
  const rows = rowsFrom(query.data);
  const pageResult = Array.isArray(query.data) ? undefined : query.data;
  const visible = search && !screen.searchParam
    ? rows.filter((row) => screen.columns.some(([key]) => String(row[key] ?? '').toLowerCase().includes(search.toLowerCase())))
    : rows;
  const actions = screen.actions?.filter((action) => user?.permissions.includes(action.permission)) ?? [];
  const editPermission = screen.permission.replace(/_VIEW$/, '_CREATE');
  const canCreate = screen.create && user?.permissions.includes(editPermission);
  const canExport = screen.exportPath && user?.permissions.includes(screen.permission.replace(/_VIEW$/, '_EXPORT'));
  const isLeadList = screen.slug === 'leads' || screen.slug === 'my-day';
  const columns = screen.columns.map(([key, label]) => ({
    key, title: label, dataIndex: key,
    render: (value: unknown, row: Row) => key.toLowerCase().includes('status') && value
      ? <Tag color={/ACTIVE|DONE|APPROVED|DELIVERED|CONNECTED|PAID/.test(String(value)) ? 'green' : /REJECTED|FAILED|OVERDUE|CANCELLED/.test(String(value)) ? 'red' : 'blue'}>{titleCase(String(value))}</Tag>
      : key === screen.columns[0][0] && row.id != null
        ? <button className="text-button" onClick={() => setSelected(row)}>{display(value ?? row.id, key)}</button>
        : display(value, key),
  }));
  return <>
    {context}
    <header className="page-header">
      <div><h1>{screen.title}</h1><p className="muted">{pageResult?.totalElements ?? rows.length} records</p></div>
      <div className="actions">
        {canExport && <Button icon={<Download size={16} />} onClick={() => void download(screen.exportPath!, screen.slug + '.xlsx').catch((e) => notice.error(errorText(e)))}>Export</Button>}
        {canCreate && <Button type="primary" icon={<Plus size={16} />} onClick={() => { save.reset(); setOpen(true); }}>Create</Button>}
        {screen.slug === 'calls' && user?.permissions.includes('CALL_CREATE') && <Button type="primary" icon={<Plus size={16} />} onClick={() => setCallLead(null)}>Log call</Button>}
        {screen.slug === 'orders' && user?.permissions.includes('ORDER_CREATE') && <Button type="primary" icon={<Plus size={16} />} onClick={() => setOrderOpen(true)}>New order</Button>}
      </div>
    </header>
    {screen.slug === 'attendance' && user?.permissions.includes('ATTENDANCE_CLOCK') && <AttendanceClock />}
    {screen.slug === 'my-day' && user?.permissions.includes('CALL_VIEW') && <CallDaySummary />}
    <section className="panel data-panel">
      <div className="table-tools">
        <Input.Search placeholder={'Search ' + screen.title.toLowerCase()} prefix={<Search size={16} />} allowClear onSearch={(value) => { setSearch(value.trim()); setPage(1); }} />
      </div>
      {query.isError ? <Alert type="error" showIcon message={errorText(query.error)} action={<Button onClick={() => void query.refetch()}>Retry</Button>} />
        : <Table<Row> loading={query.isFetching} rowKey={(row) => String(row.id ?? row.settingKey ?? row.name ?? JSON.stringify(row))}
          columns={columns} dataSource={visible} scroll={{ x: 'max-content' }}
          locale={{ emptyText: <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description={search ? 'No matching records' : 'No records yet'} /> }}
          pagination={pageResult?.totalElements != null ? { current: page, pageSize, total: pageResult.totalElements, onChange: setPage, showSizeChanger: false } : { pageSize, showSizeChanger: false }} />}
    </section>
    <Drawer title={screen.title} open={!!selected} onClose={() => setSelected(undefined)} width={480}>
      {selected && <><dl className="record-details">{Object.entries(selected).filter(([, value]) => typeof value !== 'object' || value === null).map(([key, value]) =>
        <div key={key}><dt>{titleCase(key.replace(/([A-Z])/g, ' $1'))}</dt><dd>{display(value, key)}</dd></div>)}</dl>
        <div className="actions">
          {isLeadList && selected.phone != null && <><Button href={'tel:' + String(selected.phone)}>Call</Button><Button href={'https://wa.me/91' + String(selected.phone).replace(/\D/g, '').slice(-10)} target="_blank" rel="noreferrer">Open WhatsApp</Button></>}
          {isLeadList && user?.permissions.includes('CALL_CREATE') && <Button onClick={() => { setCallLead(selected); setSelected(undefined); }}>Log call</Button>}
          {actions.map((action) => <Button key={action.label} onClick={() => Modal.confirm({
            title: action.label + '?',
            onOk: async () => {
              try {
                await api.request({ method: action.method ?? 'patch', url: action.path(selected), data: action.body });
                setSelected(undefined);
                await cache.invalidateQueries({ queryKey: ['resource', screen.slug] });
              } catch (error) { void notice.error(errorText(error)); throw error; }
            },
          })}>{action.label}</Button>)}
        </div>
        {isLeadList && user?.permissions.includes('TEMPLATE_VIEW') && <TemplatePicker key={String(selected.id)} lead={selected} />}
        {screen.slug === 'calls' && <CallRecording key={String(selected.id)} call={selected} refresh={() => {
          void read<Row>('/calls/' + selected.id).then(setSelected).catch((failure) => notice.error(errorText(failure)));
          void query.refetch();
        }} />}
        {screen.slug === 'campaigns' && <CampaignDetails key={String(selected.id)} campaign={selected} refresh={() => {
          void read<Row>('/campaigns/' + selected.id).then(setSelected).catch((failure) => notice.error(errorText(failure)));
          void query.refetch();
        }} />}
        {screen.slug === 'prescriptions' && <PrescriptionReview key={String(selected.id)} id={Number(selected.id)} saved={() => {
          setSelected(undefined);
          void notice.success('Prescription decision saved');
          void query.refetch();
        }} />}
      </>}
    </Drawer>
    <Drawer title="New order" width={570} open={orderOpen} onClose={() => setOrderOpen(false)} destroyOnClose>
      {orderOpen && <OrderForm saved={() => {
        setOrderOpen(false);
        void notice.success('Order created');
        void query.refetch();
      }} />}
    </Drawer>
    <Drawer title="Log phone call" width={480} open={callLead !== undefined} onClose={() => setCallLead(undefined)} destroyOnClose>
      {callLead !== undefined && <CallLogForm lead={callLead ?? undefined} saved={() => {
        setCallLead(undefined);
        void notice.success('Call logged');
        void cache.invalidateQueries({ queryKey: ['resource', 'calls'] });
        void cache.invalidateQueries({ queryKey: ['dashboard'] });
        void cache.invalidateQueries({ queryKey: ['my-call-day'] });
      }} />}
    </Drawer>
    <Drawer title={'Create record'} open={open} onClose={() => setOpen(false)} width={480} destroyOnClose>
      {save.error && <Alert type="error" showIcon message={errorText(save.error)} />}
      <Form layout="vertical" onFinish={(values: Row) => save.mutate(values)}>
        {screen.create?.map((field) => <FieldInput field={field} key={field.key} />)}
        <Button type="primary" htmlType="submit" loading={save.isPending}>Save record</Button>
      </Form>
    </Drawer>
  </>;
}
