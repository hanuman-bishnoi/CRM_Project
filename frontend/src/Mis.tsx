import { Alert, Button, Input, Select, Skeleton } from 'antd';
import { FileDown } from 'lucide-react';
import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { download, errorText, read } from './api';
import { useAuth } from './auth';
import { display, rowsFrom, titleCase, type Row } from './record-data';

type Report = { date: string; snapshot: boolean; generatedAt?: string; metrics: Record<string, unknown> };
export function Mis() {
  const { user } = useAuth();
  const [date, setDate] = useState('');
  const [branchId, setBranch] = useState<number>();
  const [error, setError] = useState('');
  const branches = useQuery({ queryKey: ['mis-branches'], enabled: !!user?.permissions.includes('BRANCH_VIEW'), queryFn: () => read<Row[]>('/branches') });
  const report = useQuery({ queryKey: ['mis', date, branchId], queryFn: () => read<Report>('/reports/daily-mis', { date: date || undefined, branchId }) });

  function exportReport(format: 'excel' | 'pdf') {
    const query = new URLSearchParams();
    if (date) query.set('date', date);
    if (branchId) query.set('branchId', String(branchId));
    setError('');
    void download('/reports/daily-mis/' + format + '?' + query, format === 'excel' ? 'daily-mis.xlsx' : 'daily-mis.pdf').catch((failure) => setError(errorText(failure)));
  }

  return <>
    <header className="page-header"><div><h1>Daily MIS</h1><p className="muted">{report.data?.snapshot ? 'Saved daily snapshot' : 'Operational report'}{report.data?.date ? ' · ' + display(report.data.date) : ''}</p></div>
      <div className="actions">{user?.permissions.includes('MIS_EXPORT') && <>
        <Button icon={<FileDown size={16} />} onClick={() => exportReport('excel')}>Excel</Button>
        <Button icon={<FileDown size={16} />} onClick={() => exportReport('pdf')}>PDF</Button>
      </>}</div>
    </header>
    <div className="panel operational-banner">
      <Input aria-label="Report date" type="date" value={date} onChange={(event) => setDate(event.target.value)} style={{ width: 180 }} />
      {branches.data && <Select aria-label="Branch" placeholder="All accessible branches" allowClear value={branchId} onChange={setBranch} style={{ minWidth: 190 }}
        options={rowsFrom(branches.data).map((row) => ({ value: Number(row.id), label: String(row.name) }))} />}
      <Button onClick={() => { setDate(''); setBranch(undefined); }}>Reset filters</Button>
    </div>
    {(error || report.error) && <Alert showIcon type="error" message={error || errorText(report.error)} />}
    {report.isLoading && <Skeleton active />}
    {report.data && <div className="metric-grid">{Object.entries(report.data.metrics).filter(([, value]) => typeof value === 'number' || typeof value === 'string').map(([key, value]) =>
      <section className="panel metric" key={key}><p>{titleCase(key.replace(/([A-Z])/g, ' $1'))}</p><strong>{display(value)}</strong></section>)}</div>}
  </>;
}
