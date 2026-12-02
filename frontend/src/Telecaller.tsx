import { Alert, Button, Checkbox, Form, Input, InputNumber, Select, Upload, message } from 'antd';
import { Phone, UploadCloud } from 'lucide-react';
import { useMutation, useQuery } from '@tanstack/react-query';
import { useEffect, useState } from 'react';
import { api, errorText, read } from './api';
import { useAuth } from './auth';
import { rowsFrom, titleCase, type Row } from './record-data';

export function CallDaySummary() {
  const day = useQuery({ queryKey: ['my-call-day'], queryFn: () => read<{ summary: Record<string, number> }>('/calls/my-day') });
  if (day.error) return <Alert showIcon type="error" message={errorText(day.error)} />;
  if (!day.data) return null;
  const metrics = [['leadsInQueue', 'Leads in queue'], ['callsToday', 'Calls logged'], ['followUpsDue', 'Follow-ups today'], ['followUpsOverdue', 'Overdue']];
  return <div className="metric-grid">{metrics.map(([key, label]) => <div className="panel metric" key={key}><p>{label}</p><strong>{day.data!.summary[key]}</strong></div>)}</div>;
}

export function TemplatePicker({ lead }: { lead: Row }) {
  const [selected, setSelected] = useState<number>();
  const [notice, context] = message.useMessage();
  const templates = useQuery({ queryKey: ['lead-templates'], queryFn: () => read<{ content: Row[] }>('/templates') });
  const render = useMutation({
    mutationFn: (id: number) => api.post<{ body: string; whatsappLink?: string; missingVariables: string[] }>('/templates/' + id + '/render', { recipientType: 'LEAD', recipientId: lead.id }),
  });
  const result = render.data?.data;
  return <section className="workflow-panel">
    {context}
    <strong>Message template</strong>
    <Select aria-label="Message template" value={selected} onChange={(id) => { setSelected(id); render.mutate(id); }} placeholder="Pick a template"
      loading={templates.isFetching || render.isPending} options={rowsFrom(templates.data).map((row) => ({ value: Number(row.id), label: String(row.name) }))} />
    {(templates.error ?? render.error) && <Alert showIcon type="error" message={errorText(templates.error ?? render.error)} />}
    {result && <>
      <Input.TextArea value={result.body} readOnly rows={4} />
      {result.missingVariables?.length > 0 && <Alert type="warning" message={'Missing template values: ' + result.missingVariables.join(', ')} />}
      <div className="actions">
        <Button onClick={() => void navigator.clipboard.writeText(result.body).then(() => notice.success('Copied')).catch((error) => notice.error(errorText(error)))}>Copy text</Button>
        {result.whatsappLink?.startsWith('https://wa.me/') && <Button href={result.whatsappLink} target="_blank" rel="noreferrer">Open in WhatsApp</Button>}
      </div>
    </>}
  </section>;
}

export function CallLogForm({ saved, lead }: { saved: (id: number) => void; lead?: Row }) {
  const statuses = ['CONNECTED', 'NOT_REACHABLE', 'BUSY', 'NO_ANSWER', 'SWITCHED_OFF', 'WRONG_NUMBER'];
  const dispositions = useQuery({
    queryKey: ['call-dispositions'], queryFn: () => read<Row[]>('/telecaller/dispositions'),
  });
  const save = useMutation({
    mutationFn: (values: Row) => api.post<{ id: number }>('/calls', {
      ...values,
      leadId: lead?.id,
      startedAt: new Date(Date.now() - Number(values.durationSec ?? 0) * 1000).toISOString(),
      direction: 'OUTBOUND',
      nextFollowUpAt: values.nextFollowUpAt ? new Date(String(values.nextFollowUpAt)).toISOString() : undefined,
    }),
    onSuccess: ({ data }) => saved(data.id),
  });
  return <Form layout="vertical" onFinish={(values: Row) => save.mutate(values)} initialValues={{ toNumber: lead?.phone, durationSec: 0 }}>
    {save.error && <Alert type="error" message={errorText(save.error)} showIcon />}
    <Form.Item name="toNumber" label="Phone number" rules={[{ required: true, pattern: /^[\d+\s-]{10,20}$/, message: 'Enter a valid telephone number.' }]}>
      <Input type="tel" suffix={lead?.phone != null && <a aria-label="Open phone dialer" href={'tel:' + String(lead.phone)}><Phone size={16} /></a>} />
    </Form.Item>
    <Form.Item name="status" label="Outcome" rules={[{ required: true }]}><Select options={statuses.map((value) => ({ value, label: titleCase(value) }))} /></Form.Item>
    <Form.Item name="durationSec" label="Duration in seconds"><InputNumber min={0} precision={0} /></Form.Item>
    <Form.Item name="dispositionId" label="Disposition"><Select allowClear options={rowsFrom(dispositions.data).filter((row) => row.active !== false).map((row) => ({ value: row.id as number, label: String(row.name) }))} /></Form.Item>
    <Form.Item name="notes" label="Notes"><Input.TextArea rows={3} maxLength={4000} /></Form.Item>
    <Form.Item name="nextFollowUpAt" label="Next follow-up">
      <Input type="datetime-local" disabled={!lead?.id} />
    </Form.Item>
    <Button htmlType="submit" type="primary" loading={save.isPending}>Save call</Button>
  </Form>;
}

export function CallRecording({ call, refresh }: { call: Row; refresh: () => void }) {
  const { user } = useAuth();
  const [file, setFile] = useState<File>();
  const [consent, setConsent] = useState(false);
  const [audio, setAudio] = useState<string>();
  const [notice, context] = message.useMessage();
  const playback = useMutation({
    mutationFn: () => api.get<Blob>('/calls/' + call.id + '/recording', { responseType: 'blob' }),
    onSuccess: ({ data }) => setAudio(URL.createObjectURL(data)),
    onError: (error) => { void notice.error(errorText(error)); },
  });
  useEffect(() => () => { if (audio) URL.revokeObjectURL(audio); }, [audio]);
  const upload = useMutation({
    mutationFn: () => {
      if (!file || !consent) throw new Error('Select an audio file and confirm consent.');
      const data = new FormData();
      data.append('file', file);
      data.append('consentCaptured', 'true');
      return api.post('/calls/' + call.id + '/recording', data);
    },
    onSuccess: () => { setFile(undefined); setConsent(false); refresh(); void notice.success('Recording uploaded'); },
    onError: (error) => { void notice.error(errorText(error)); },
  });
  return <section className="recording-panel">
    {context}
    {call.recordingId != null && user?.permissions.includes('CALL_RECORDING_PLAY') && (
      audio ? <audio controls src={audio} /> : <Button loading={playback.isPending} onClick={() => playback.mutate()}>Load recording</Button>
    )}
    {call.recordingId == null && user?.permissions.includes('CALL_RECORDING_UPLOAD') && <>
      <Upload beforeUpload={(item) => { setFile(item); return false; }} accept=".mp3,.m4a,.wav" maxCount={1} onRemove={() => setFile(undefined)}
        fileList={file ? [{ uid: 'recording', name: file.name }] : []}>
        <Button icon={<UploadCloud size={16} />}>Select recording</Button>
      </Upload>
      <Checkbox checked={consent} onChange={(event) => setConsent(event.target.checked)}>Recording consent was captured</Checkbox>
      <Button loading={upload.isPending} onClick={() => upload.mutate()} disabled={!consent || !file}>Upload recording</Button>
    </>}
  </section>;
}
