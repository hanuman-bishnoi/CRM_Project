import { Alert, Button, Input, Result, Upload, message } from 'antd';
import { Copy, FilePlus2, UploadCloud } from 'lucide-react';
import { useMutation } from '@tanstack/react-query';
import { useState } from 'react';
import { api, authRequest, errorText } from './api';
import { display } from './record-data';

export function PatientUploadLink({ patientId }: { patientId: number }) {
  const [notice, context] = message.useMessage();
  const issue = useMutation({
    mutationFn: () => api.post<{ token: string; expiresAt: string }>('/prescriptions/patient/' + patientId + '/upload-link'),
  });
  const result = issue.data?.data;
  const url = result ? new URL('/submit-prescription#' + result.token, window.location.origin).href : '';
  return <section className="workflow-panel">
    {context}
    <strong>Patient prescription upload</strong>
    {issue.error && <Alert showIcon type="error" message={errorText(issue.error)} />}
    {result ? <>
      <p className="muted">Single-use link. Expires {display(result.expiresAt)}.</p>
      <Input aria-label="Patient upload link" value={url} readOnly onFocus={(event) => event.target.select()} />
      <Button icon={<Copy size={16} />} onClick={() => void navigator.clipboard.writeText(url).then(() => notice.success('Link copied')).catch((failure) => notice.error(errorText(failure)))}>Copy upload link</Button>
    </> : <Button icon={<FilePlus2 size={16} />} loading={issue.isPending} onClick={() => issue.mutate()}>Create patient upload link</Button>}
  </section>;
}

export function PatientUpload() {
  const [token] = useState(() => {
    const value = window.location.hash.slice(1);
    if (/^[A-Za-z0-9_-]{43}$/.test(value)) return value;
    return '';
  });
  const [file, setFile] = useState<File>();
  const [completed, setCompleted] = useState(false);
  const send = useMutation({
    mutationFn: () => {
      if (!file || !token) throw new Error('A valid link and a prescription file are required.');
      const payload = new FormData();
      payload.append('token', token);
      payload.append('file', file);
      return authRequest('/public/prescription-upload', payload);
    },
    onSuccess: () => {
      window.history.replaceState(null, '', window.location.pathname);
      setCompleted(true);
      setFile(undefined);
    },
  });
  return <main className="upload-guest">
    <section className="panel import-panel">
      {completed ? <Result status="success" title="Prescription submitted" subTitle="A pharmacist will review the file." /> :
        !token ? <Result status="warning" title="Upload link unavailable" subTitle="Ask your care team for a new prescription upload link." /> : <>
          <h1>Upload your prescription</h1>
          <p className="muted">Choose a clear photo or PDF. This link accepts one prescription file.</p>
          {send.error && <Alert showIcon type="error" message={errorText(send.error)} />}
          <Upload.Dragger accept=".jpg,.jpeg,.png,.webp,.pdf" maxCount={1} disabled={send.isPending}
            beforeUpload={(item) => { setFile(item); return false; }} onRemove={() => setFile(undefined)}
            fileList={file ? [{ uid: 'prescription', name: file.name }] : []}>
            <p className="ant-upload-drag-icon"><UploadCloud size={26} /></p><p>Choose or drop your file</p>
          </Upload.Dragger>
          <Button type="primary" loading={send.isPending} disabled={!file} onClick={() => send.mutate()}>Submit prescription</Button>
        </>}
    </section>
  </main>;
}
