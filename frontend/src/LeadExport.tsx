import { Alert, Button, Checkbox, Modal, Select } from 'antd';
import { Download } from 'lucide-react';
import { useState } from 'react';
import { download, errorText } from './api';

const columns = [
  ['id', 'Lead ID'], ['name', 'Name'], ['phone', 'Phone'], ['source', 'Source'], ['status', 'Status'],
  ['assignee', 'Assigned to'], ['city', 'City'], ['lastContacted', 'Last contacted'],
  ['nextFollowUp', 'Next follow-up'], ['created', 'Created'],
] as const;

export function LeadExport({ query }: { query: string }) {
  const [open, setOpen] = useState(false);
  const [fields, setFields] = useState<string[]>(columns.map(([id]) => id));
  const [format, setFormat] = useState('xlsx');
  const [working, setWorking] = useState(false);
  const [error, setError] = useState('');
  async function save() {
    setWorking(true);
    setError('');
    const params = new URLSearchParams({ format, fields: fields.join(',') });
    if (query) params.set('query', query);
    try {
      await download('/leads/export?' + params, 'leads.' + format);
      setOpen(false);
    } catch (failure) {
      setError(errorText(failure));
    } finally {
      setWorking(false);
    }
  }
  return <>
    <Button icon={<Download size={16} />} onClick={() => setOpen(true)}>Export</Button>
    <Modal open={open} title="Export leads" okText="Download" onCancel={() => setOpen(false)}
      onOk={() => void save()} confirmLoading={working} okButtonProps={{ disabled: !fields.length }}>
      <div className="import-panel">
        {error && <Alert showIcon type="error" message={error} />}
        <label htmlFor="lead-export-format">File format</label>
        <Select id="lead-export-format" value={format} onChange={setFormat} options={[{ value: 'xlsx', label: 'Excel (.xlsx)' }, { value: 'csv', label: 'CSV (.csv)' }]} />
        <div>Columns</div>
        <Checkbox.Group options={columns.map(([value, label]) => ({ value, label }))} value={fields} onChange={setFields} />
        {query && <p className="muted">Applied search: {query}</p>}
      </div>
    </Modal>
  </>;
}
