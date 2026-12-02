import { Alert, Button, Form, Input, InputNumber, Select, Table, Typography } from 'antd';
import { useMutation, useQuery } from '@tanstack/react-query';
import { api, errorText, read } from './api';
import { useAuth } from './auth';
import { titleCase, type Row } from './record-data';

export function CampaignDetails({ campaign, refresh }: { campaign: Row; refresh: () => void }) {
  const { user } = useAuth();
  const canEdit = user?.permissions.includes('CAMPAIGN_EDIT') ?? false;
  const path = '/campaigns/' + campaign.id;
  const stats = useQuery({ queryKey: ['campaign-progress', campaign.id], queryFn: () => read<Row[]>(path + '/progress') });
  const agents = useQuery({ queryKey: ['campaign-assignable'], enabled: canEdit, queryFn: () => read<Row[]>('/users/assignable') });
  const assignment = useMutation({
    mutationFn: (form: { city?: string; maxLeads?: number; assignToUserIds: number[] }) => api.post(path + '/leads', form),
    onSuccess: () => { refresh(); void stats.refetch(); },
  });
  const status = useMutation({
    mutationFn: (value: string) => api.patch(path + '/status', { status: value }),
    onSuccess: refresh,
  });
  return <section className="workflow-panel">
    <Typography.Title level={5}>Agent progress</Typography.Title>
    {stats.isError ? <Alert showIcon type="error" message={errorText(stats.error)} /> : <Table<Row> size="small" pagination={false} rowKey={(row) => String(row.userId)} loading={stats.isFetching} dataSource={stats.data} columns={[
      { dataIndex: 'userName', title: 'Agent' }, { dataIndex: 'assigned', title: 'Assigned' },
      { dataIndex: 'called', title: 'Called' }, { dataIndex: 'connected', title: 'Connected' },
    ]} />}
    {canEdit && <>
      <Typography.Title level={5}>Assign leads</Typography.Title>
      {assignment.error && <Alert showIcon type="error" message={errorText(assignment.error)} />}
      {assignment.isSuccess && <Alert showIcon type="success" message="Campaign leads updated" />}
      <Form layout="vertical" onFinish={(form) => assignment.mutate(form)}>
        <Form.Item name="city" label="Filter by city"><Input /></Form.Item>
        <Form.Item name="maxLeads" label="Maximum leads" rules={[{ required: true }]}><InputNumber min={1} precision={0} /></Form.Item>
        <Form.Item name="assignToUserIds" label="Telecallers" rules={[{ required: true }]}>
          <Select mode="multiple" options={agents.data?.filter((user) => user.roleCode === 'TELECALLER').map((user) => ({ value: Number(user.id), label: String(user.name) }))} loading={agents.isFetching} />
        </Form.Item>
        {agents.isError && <Alert showIcon type="error" message={errorText(agents.error)} />}
        <Button type="primary" htmlType="submit" loading={assignment.isPending}>Assign leads</Button>
      </Form>
      <Typography.Title level={5}>Campaign status</Typography.Title>
      {status.error && <Alert showIcon type="error" message={errorText(status.error)} />}
      <Select aria-label="Campaign status" value={String(campaign.status)} loading={status.isPending} onChange={(value) => status.mutate(value)} options={['DRAFT', 'ACTIVE', 'PAUSED', 'COMPLETED', 'CANCELLED'].map((value) => ({ label: titleCase(value), value }))} />
    </>}
  </section>;
}
