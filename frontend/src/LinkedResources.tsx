import { Alert, Button, Descriptions, Empty, Select, Skeleton, Timeline } from 'antd';
import { Download } from 'lucide-react';
import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { download, errorText, read } from './api';
import { display, titleCase } from './record-data';

export function LinkedFiles({ parent, id }: { parent: 'tasks' | 'employees'; id: number }) {
  const [error, setError] = useState('');
  const category = parent === 'tasks' ? 'attachments' : 'documents';
  const path = '/' + parent + '/' + id + '/' + category;
  const list = useQuery({ queryKey: ['linked-files', path], queryFn: () => read<{ id: number; docType?: string; caption?: string }[]>(path) });
  return <section className="workflow-panel">
    <strong>{parent === 'tasks' ? 'Task attachments' : 'Employee documents'}</strong>
    {(list.error || error) && <Alert showIcon type="error" message={error || errorText(list.error)} />}
    {list.isLoading ? <Skeleton active paragraph={{ rows: 1 }} /> : list.data?.length ? list.data.map((file) =>
      <div className="summary-row" key={file.id}><span>{file.caption || (file.docType ? titleCase(file.docType) : 'Attachment #' + file.id)}</span>
        <Button size="small" icon={<Download size={15} />} onClick={() => {
          setError('');
          void download(path + '/' + file.id + '/download', category + '-' + file.id).catch((failure) => setError(errorText(failure)));
        }}>Download</Button></div>) : !list.error && <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="No files attached" />}
  </section>;
}

export function ScriptRevisions({ id }: { id: number }) {
  const [selected, setSelected] = useState<number>();
  const base = '/telecaller/scripts/' + id + '/revisions';
  const versions = useQuery({ queryKey: ['script-revisions', id], queryFn: () => read<{ versionNo: number; title: string; revisedAt: string }[]>(base) });
  const active = selected ?? versions.data?.[0]?.versionNo;
  const detail = useQuery({ queryKey: ['script-revision', id, active], enabled: !!active,
    queryFn: () => read<{ bodyHtml: string; complianceNote?: string; revisedAt: string }>(base + '/' + active) });
  return <section className="workflow-panel">
    <strong>Script version history</strong>
    {(versions.error ?? detail.error) && <Alert showIcon type="error" message={errorText(versions.error ?? detail.error)} />}
    <Select aria-label="Script version" value={active} onChange={setSelected} placeholder="Select version"
      options={versions.data?.map((version) => ({ value: version.versionNo, label: 'Version ' + version.versionNo + ' · ' + display(version.revisedAt) }))} />
    {detail.data && <Descriptions column={1} items={[
      { key: 'body', label: 'Script', children: <p className="script-body">{detail.data.bodyHtml.replace(/<[^>]*>/g, ' ').replace(/[ \t]+/g, ' ').trim()}</p> },
      { key: 'compliance', label: 'Compliance', children: detail.data.complianceNote ?? '—' },
    ]} />}
  </section>;
}

export function TaskActivity({ id }: { id: number }) {
  const [size, setSize] = useState(20);
  const activity = useQuery({
    queryKey: ['task-activity', id, size],
    queryFn: () => read<{ content: { id: number; action: string; description: string; userName?: string; createdAt: string }[]; last: boolean }>(
      '/tasks/' + id + '/activity', { size }),
  });
  return <section className="workflow-panel">
    <strong>Activity history</strong>
    {activity.error ? <Alert showIcon type="error" message={errorText(activity.error)} /> :
      activity.isLoading ? <Skeleton active paragraph={{ rows: 1 }} /> :
        activity.data?.content.length ? <Timeline items={activity.data.content.map((event) => ({
          key: String(event.id), children: <><div>{event.description ?? titleCase(event.action)}</div>
            <p className="muted">{event.userName ? event.userName + ' · ' : ''}{display(event.createdAt)}</p></>,
        }))} /> : <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="No activity yet" />}
    {activity.data && !activity.data.last && size < 100 && <Button loading={activity.isFetching} onClick={() => setSize(size + 20)}>Show earlier activity</Button>}
  </section>;
}
