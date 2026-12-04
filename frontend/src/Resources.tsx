import { Alert, Button, Drawer, Empty, Form, Input, InputNumber, Modal, Select, Table, Tag, message } from 'antd';
import { Download, Plus, Search } from 'lucide-react';
import { isAxiosError } from 'axios';
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState, type Key } from 'react';
import { Link } from 'react-router-dom';
import { api, download, errorText, read } from './api';
import { useAuth } from './auth';
import type { Field, Screen } from './catalog';
import { CallDaySummary, CallLogForm, CallRecording, TemplatePicker } from './Telecaller';
import { CampaignDetails } from './Campaign';
import { AttendanceClock, OrderForm, PrescriptionReview } from './Operations';
import { LeadExport } from './LeadExport';
import { BulkActions } from './BulkActions';
import { LinkedFiles, ScriptRevisions, TaskActivity } from './LinkedResources';
import { PatientUploadLink } from './PatientUpload';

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
  const [pendingLead, setPendingLead] = useState<Row>();
  const [bulkKeys, setBulkKeys] = useState<Key[]>([]);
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
  const bulkTarget = screen.slug === 'users' && user?.permissions.includes('USER_EDIT') ? 'users'
    : screen.slug === 'leave-approvals' ? 'leave' : undefined;
  const canExport = screen.exportPath && user?.permissions.includes(screen.permission.replace(/_VIEW$/, '_EXPORT'));
  const isLeadList = screen.slug === 'leads' || screen.slug === 'my-day';
  const duplicate = screen.slug === 'leads' && isAxiosError<{ error?: string; existingId?: number }>(save.error)
    && save.error.response?.data?.error === 'DUPLICATE' ? save.error.response.data : undefined;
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
        {canExport && (screen.slug === 'leads' ? <LeadExport query={search} /> :
          <Button icon={<Download size={16} />} onClick={() => void download(screen.exportPath!, screen.slug + '.xlsx').catch((e) => notice.error(errorText(e)))}>Export</Button>)}
        {screen.slug === 'leads' && user?.permissions.includes('LEAD_IMPORT') && <Link className="ant-btn ant-btn-default" to="/leads/import">Import leads</Link>}
        {screen.slug === 'leads' && user?.permissions.includes('LEAD_MERGE') && <Link className="ant-btn ant-btn-default" to="/leads/duplicates">Review duplicates</Link>}
        {screen.slug === 'leads' && <Link className="ant-btn ant-btn-default" to="/leads/board">Lead board</Link>}
        {screen.slug === 'deals' && user?.permissions.includes('PIPELINE_VIEW') && <Link className="ant-btn ant-btn-default" to="/sales/board">Sales pipeline</Link>}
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
        {bulkTarget && <BulkActions target={bulkTarget} ids={bulkKeys.map(Number)} refresh={() => { setBulkKeys([]); void query.refetch(); }} />}
      </div>
      {query.isError ? <Alert type="error" showIcon message={errorText(query.error)} action={<Button onClick={() => void query.refetch()}>Retry</Button>} />
        : <Table<Row> loading={query.isFetching} rowKey={(row) => String(row.id ?? row.settingKey ?? row.name ?? JSON.stringify(row))}
          columns={columns} dataSource={visible} scroll={{ x: 'max-content' }}
          rowSelection={bulkTarget ? { selectedRowKeys: bulkKeys, onChange: setBulkKeys } : undefined}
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
        {(screen.slug === 'tasks' || screen.slug === 'employees') &&
          <LinkedFiles key={String(selected.id)} parent={screen.slug} id={Number(selected.id)} />}
        {screen.slug === 'tasks' && <TaskActivity key={'activity-' + selected.id} id={Number(selected.id)} />}
        {screen.slug === 'call-scripts' && <ScriptRevisions key={String(selected.id)} id={Number(selected.id)} />}
        {screen.slug === 'patients' && user?.permissions.includes('PRESCRIPTION_UPLOAD') &&
          <PatientUploadLink key={String(selected.id)} patientId={Number(selected.id)} />}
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
      {duplicate ? <Alert type="warning" showIcon message="A lead has matching contact details"
        description={duplicate.existingId && <div className="actions">
          <Button onClick={() => void read<Row>('/leads/' + duplicate.existingId).then((row) => { setOpen(false); setSelected(row); }).catch((failure) => notice.error(errorText(failure)))}>Open existing lead</Button>
          {pendingLead && user?.permissions.includes('LEAD_MERGE') &&
            <Button loading={save.isPending} onClick={() => save.mutate({ ...pendingLead, forceCreate: true })}>Keep both</Button>}
        </div>} /> : save.error && <Alert type="error" showIcon message={errorText(save.error)} />}
      <Form layout="vertical" onFinish={(values: Row) => { setPendingLead(values); save.mutate(values); }}>
        {screen.create?.map((field) => <FieldInput field={field} key={field.key} />)}
        <Button type="primary" htmlType="submit" loading={save.isPending}>Save record</Button>
      </Form>
    </Drawer>
  </>;
}
