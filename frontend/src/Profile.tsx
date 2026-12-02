import { Alert, Button, Form, Input, Popconfirm, Table, Tabs, Tag, message } from 'antd';
import { useMutation, useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { api, errorText, read } from './api';
import { useAuth } from './auth';
import { display } from './record-data';

type Device = { id: number; ipAddress: string; userAgent: string; lastActiveAt: string; current: boolean };
type Factor = { secret: string; otpAuthUri: string; backupCodes: string[] };

export function Profile() {
  const auth = useAuth();
  const [notice, context] = message.useMessage();
  const [factor, setFactor] = useState<Factor>();
  const [codes, setCodes] = useState<string[]>();
  const devices = useQuery({ queryKey: ['sessions'], queryFn: () => read<Device[]>('/auth/sessions') });
  const revoke = useMutation({ mutationFn: (id: number) => api.delete('/auth/sessions/' + id), onSuccess: () => devices.refetch() });
  const password = useMutation({
    mutationFn: (fields: { currentPassword: string; newPassword: string }) => api.post('/auth/change-password', fields),
    onSuccess: () => auth.signOut(),
  });
  const setup = useMutation({ mutationFn: () => api.post<Factor>('/auth/2fa/setup'), onSuccess: ({ data }) => setFactor(data) });
  const enable = useMutation({
    mutationFn: (code: string) => api.post('/auth/2fa/enable', { code }),
    onSuccess: () => { setCodes(factor?.backupCodes); setFactor(undefined); void notice.success('Two-factor authentication enabled'); },
  });
  return <>
    {context}
    <header className="page-header"><div><h1>My profile</h1><p className="muted">{auth.user?.roleName} · {auth.user?.tenantName}</p></div></header>
    <section className="panel">
      <Tabs items={[
        { key: 'details', label: 'Details', children: <dl className="record-details"><div><dt>Name</dt><dd>{auth.user?.name}</dd></div><div><dt>Email</dt><dd>{auth.user?.email}</dd></div><div><dt>Role</dt><dd>{auth.user?.roleName}</dd></div></dl> },
        { key: 'password', label: 'Password', children: <Form layout="vertical" onFinish={(values) => password.mutate(values)} className="profile-form">
          {password.error && <Alert showIcon type="error" message={errorText(password.error)} />}
          <Form.Item label="Current password" name="currentPassword" rules={[{ required: true }]}><Input.Password autoComplete="current-password" /></Form.Item>
          <Form.Item label="New password" name="newPassword" rules={[{ required: true, min: 8, max: 72 }]}><Input.Password autoComplete="new-password" /></Form.Item>
          <Button htmlType="submit" type="primary" loading={password.isPending}>Update and sign out</Button>
        </Form> },
        { key: 'devices', label: 'Sessions and devices', children: <>
          {(devices.error ?? revoke.error) && <Alert showIcon type="error" message={errorText(devices.error ?? revoke.error)} />}
          <Table<Device> rowKey="id" dataSource={devices.data} loading={devices.isFetching} scroll={{ x: 'max-content' }} pagination={false} columns={[
            { title: 'Device', dataIndex: 'userAgent' }, { title: 'IP address', dataIndex: 'ipAddress' },
            { title: 'Last active', dataIndex: 'lastActiveAt', render: (date: string) => display(date) },
            { title: 'Session', render: (_, row) => row.current ? <Tag color="green">Current</Tag> :
              <Popconfirm title="Sign this device out?" onConfirm={() => revoke.mutateAsync(row.id)}><Button size="small" danger>Sign out</Button></Popconfirm> },
          ]} />
        </> },
        { key: '2fa', label: 'Two-factor authentication', children: <div className="profile-form">
          {(setup.error ?? enable.error) && <Alert showIcon type="error" message={errorText(setup.error ?? enable.error)} />}
          {!factor && !codes && <Button onClick={() => setup.mutate()} loading={setup.isPending}>Set up authenticator</Button>}
          {factor && <Form layout="vertical" onFinish={({ code }) => enable.mutate(code)}>
            <p>Add this setup key to your authenticator app.</p><p className="manual-key">{factor.secret}</p>
            <Form.Item label="Authenticator code" name="code" rules={[{ required: true, pattern: /^\d{6}$/ }]}>
              <Input autoComplete="one-time-code" inputMode="numeric" maxLength={6} />
            </Form.Item>
            <Button type="primary" htmlType="submit" loading={enable.isPending}>Verify and enable</Button>
          </Form>}
          {codes && <><p>Save these single-use backup codes in a secure place.</p><p className="manual-key">{codes.join(' · ')}</p>
            <Button onClick={() => void navigator.clipboard.writeText(codes.join('\n')).then(() => notice.success('Backup codes copied')).catch((error) => notice.error(errorText(error)))}>Copy codes</Button></>}
        </div> },
      ]} />
    </section>
  </>;
}
