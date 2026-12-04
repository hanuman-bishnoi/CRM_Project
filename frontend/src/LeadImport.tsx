import { Alert, Button, Descriptions, Empty, Select, Steps, Table, Upload } from 'antd';
import { Download, UploadCloud } from 'lucide-react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { api, download, errorText, read } from './api';
import { display, type Row } from './record-data';

type UploadResult = { batchId: number; fileName: string; columns: string[]; sampleRows: Row[]; totalRows: number; suggestedMapping: Record<string, string> };
type RowError = { rowNumber: number; column?: string; errorCode: string; message: string };
type Validation = { batchId: number; totalRows: number; validRows: number; invalidRows: number; duplicateRows: number; firstErrors: RowError[] };
type ImportResult = { batchId: number; successRows: number; failedRows: number; duplicateRows: number; errorReportFileId?: number; firstErrors: RowError[] };
type History = { id: number; fileName: string; status: string; totalRows: number; successRows: number; failedRows: number; createdAt: string };

export function LeadImport() {
  const [step, setStep] = useState(0);
  const [mapping, setMapping] = useState<Record<string, string>>({});
  const [error, setError] = useState('');
  const [historyPage, setHistoryPage] = useState(1);
  const cache = useQueryClient();
  const fieldNames = useQuery({ queryKey: ['lead-import-fields'], queryFn: () => read<Record<string, string>>('/leads/import/fields') });
  const history = useQuery({ queryKey: ['lead-import-history', historyPage], queryFn: () => read<{ content: History[]; totalElements: number }>('/leads/import/history', { page: historyPage - 1, size: 8 }) });
  const upload = useMutation({
    mutationFn: (file: File) => {
      const form = new FormData();
      form.append('file', file);
      return api.post<UploadResult>('/leads/import', form);
    },
    onSuccess: ({ data }) => {
      setMapping(data.suggestedMapping);
      setStep(1);
      void history.refetch();
    },
  });
  const validate = useMutation({
    mutationFn: () => api.post<Validation>('/leads/import/validate', { batchId: upload.data?.data.batchId, columnMapping: mapping, skipDuplicates: true }),
    onSuccess: () => setStep(2),
  });
  const process = useMutation({
    mutationFn: () => api.post<ImportResult>('/leads/import/process', { batchId: upload.data?.data.batchId, columnMapping: mapping, skipDuplicates: true }),
    onSuccess: () => {
      setStep(3);
      void history.refetch();
      void cache.invalidateQueries({ queryKey: ['resource', 'leads'] });
      void cache.invalidateQueries({ queryKey: ['resource', 'my-day'] });
      void cache.invalidateQueries({ queryKey: ['lead-board'] });
      void cache.invalidateQueries({ queryKey: ['dashboard'] });
    },
  });
  function fetchFile(path: string, name: string) {
    setError('');
    void download(path, name).catch((failure) => setError(errorText(failure)));
  }
  function reset() {
    upload.reset(); validate.reset(); process.reset();
    setStep(0);
    setError('');
  }
  const uploaded = upload.data?.data;
  const reviewed = validate.data?.data;
  const completed = process.data?.data;
  const rowErrors = step === 3 ? completed?.firstErrors : reviewed?.firstErrors;
  const warning = error || (upload.error || validate.error || process.error || fieldNames.error ? errorText(upload.error ?? validate.error ?? process.error ?? fieldNames.error) : '');
  const selected = new Set(Object.values(mapping));

  return <>
    <header className="page-header"><div><h1>Import leads</h1><p className="muted">Upload a CSV or Excel workbook and review the rows before importing.</p></div>
      <Button icon={<Download size={16} />} onClick={() => fetchFile('/leads/import/template', 'lead-import.xlsx')}>Download template</Button>
    </header>
    <section className="panel import-panel">
      <Steps current={step} responsive items={[{ title: 'Upload' }, { title: 'Map columns' }, { title: 'Review' }, { title: 'Result' }]} />
      {warning && <Alert showIcon type="error" message={warning} />}
      {step === 0 && <Upload.Dragger accept=".xlsx,.xls,.csv" maxCount={1} showUploadList={false} disabled={upload.isPending}
        beforeUpload={(file) => { upload.mutate(file); return false; }}>
        <p className="ant-upload-drag-icon"><UploadCloud size={28} /></p>
        <p>{upload.isPending ? 'Reading file…' : 'Drop a spreadsheet here or click to upload'}</p>
      </Upload.Dragger>}
      {step === 1 && uploaded && <>
        <p><strong>{uploaded.fileName}</strong> · {uploaded.totalRows} rows</p>
        <div className="mapping-grid">
          {uploaded.columns.map((column) => <div key={column}><label htmlFor={'column-' + uploaded.columns.indexOf(column)}>{column}</label>
            <Select id={'column-' + uploaded.columns.indexOf(column)} value={mapping[column]} allowClear placeholder="Skip this column"
              onChange={(value) => {
                setMapping((current) => {
                  const next = { ...current };
                  if (value) next[column] = value;
                  else delete next[column];
                  return next;
                });
              }}
              options={Object.entries(fieldNames.data ?? {}).map(([value, label]) => ({ value, label, disabled: selected.has(value) && mapping[column] !== value }))} />
          </div>)}
        </div>
        <Table<Row> size="small" rowKey={(_, index) => String(index)} dataSource={uploaded.sampleRows} pagination={false} scroll={{ x: 'max-content' }}
          columns={uploaded.columns.map((column) => ({ title: column, key: column, render: (_, row) => display(row[column]) }))} />
        <div className="actions"><Button onClick={reset}>Start over</Button><Button type="primary" loading={validate.isPending} disabled={!selected.has('name') || !selected.has('phone')} onClick={() => validate.mutate()}>Validate rows</Button></div>
      </>}
      {step === 2 && reviewed && <>
        <Descriptions size="small" bordered items={[
          { key: 'valid', label: 'Ready to import', children: reviewed.validRows }, { key: 'invalid', label: 'Invalid', children: reviewed.invalidRows },
          { key: 'duplicate', label: 'Duplicates skipped', children: reviewed.duplicateRows },
        ]} />
        <div className="actions"><Button onClick={() => { process.reset(); setStep(1); }}>Edit mapping</Button>
          <Button type="primary" disabled={!reviewed.validRows} loading={process.isPending} onClick={() => process.mutate()}>Import {reviewed.validRows} valid {reviewed.validRows === 1 ? 'row' : 'rows'}</Button></div>
      </>}
      {step === 3 && completed && <>
        <Alert showIcon type="success" message={completed.successRows + (completed.successRows === 1 ? ' lead imported' : ' leads imported')} description={completed.failedRows + ' invalid rows and ' + completed.duplicateRows + ' duplicates skipped'} />
        <div className="actions">
          {completed.errorReportFileId && <Button icon={<Download size={16} />} onClick={() => fetchFile('/leads/import/' + completed.batchId + '/errors.xlsx', 'import-errors.xlsx')}>Download error report</Button>}
          <Button onClick={reset}>Import another file</Button>
        </div>
      </>}
      {!!rowErrors?.length && step >= 2 && <Table<RowError> size="small" rowKey={(row) => String(row.rowNumber)} dataSource={rowErrors} pagination={{ pageSize: 8, showSizeChanger: false }} scroll={{ x: 'max-content' }}
        columns={[{ title: 'Row', dataIndex: 'rowNumber' }, { title: 'Column', dataIndex: 'column' }, { title: 'Issue', dataIndex: 'message' }]} />}
    </section>
    <section className="panel import-panel">
      <h2>Import history</h2>
      {history.error ? <Alert showIcon type="error" message={errorText(history.error)} /> :
        <Table<History> size="small" rowKey="id" dataSource={history.data?.content} loading={history.isFetching} scroll={{ x: 'max-content' }}
          locale={{ emptyText: <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="No imports yet" /> }}
          pagination={{ current: historyPage, pageSize: 8, total: history.data?.totalElements, onChange: setHistoryPage, showSizeChanger: false }}
          columns={[{ title: 'File', dataIndex: 'fileName' }, { title: 'Status', dataIndex: 'status' },
            { title: 'Rows', dataIndex: 'totalRows' }, { title: 'Imported', dataIndex: 'successRows' },
            { title: 'Uploaded', dataIndex: 'createdAt', render: (value) => display(value) }]} />}
    </section>
  </>;
}
