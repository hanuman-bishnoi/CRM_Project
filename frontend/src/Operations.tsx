import { Alert, Button, Checkbox, Form, Input, InputNumber, Select, Space, message } from 'antd';
import { Clock3, Plus, Trash2 } from 'lucide-react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { api, download, errorText, read } from './api';
import { display, rowsFrom, type Row } from './record-data';

export function AttendanceClock() {
  const cache = useQueryClient();
  const [withLocation, setWithLocation] = useState(false);
  const state = useQuery({ queryKey: ['attendance-today'], queryFn: () => read<Row | undefined>('/attendance/today') });
  const clock = useMutation({
    mutationFn: async (action: string) => {
      const location = withLocation && action.startsWith('clock-') ? await new Promise<GeolocationPosition>((resolve, reject) => {
        navigator.geolocation.getCurrentPosition(resolve, () => reject(new Error('Could not get your current location.')), { timeout: 8000 });
      }) : undefined;
      const data = location ? { latitude: location.coords.latitude, longitude: location.coords.longitude } : {};
      await api.post('/attendance/' + action, data);
    },
    onSuccess: async () => {
      await state.refetch();
      await cache.invalidateQueries({ queryKey: ['resource', 'attendance'] });
    },
  });
  const active = !!state.data?.clockInAt && !state.data?.clockOutAt;
  return <section className="panel operational-banner">
    <Clock3 size={22} /><div><strong>Today’s shift</strong><p className="muted">{active ? 'Clocked in ' + display(state.data?.clockInAt) : state.data?.clockOutAt ? 'Shift finished' : 'Ready to clock in'}</p></div>
    {state.error && <Alert type="error" showIcon message={errorText(state.error)} />}
    {clock.error && <Alert type="error" showIcon message={errorText(clock.error)} />}
    {!state.data?.clockOutAt && !state.error && <>
      <Checkbox checked={withLocation} onChange={(event) => setWithLocation(event.target.checked)}>Include current location</Checkbox>
      {active && <Button disabled={clock.isPending} onClick={() => clock.mutate(state.data?.onBreak ? 'break/end' : 'break/start')}>{state.data?.onBreak ? 'End break' : 'Start break'}</Button>}
      <Button type="primary" disabled={state.isLoading} loading={clock.isPending} onClick={() => clock.mutate(active ? 'clock-out' : 'clock-in')}>{active ? 'Clock out' : 'Clock in'}</Button>
    </>}
  </section>;
}

type Prescription = { fileId?: number; items?: { id: number; medicineId?: number; medicineName: string; medicineNameRaw?: string }[]; diagnosis?: string; notes?: string };
type ReviewContext = { prescription: Prescription; allergyWarnings: string[]; scheduleWarnings: string[]; stockWarnings: string[] };
export function PrescriptionReview({ id, saved }: { id: number; saved: () => void }) {
  const [form] = Form.useForm();
  const [notice, context] = message.useMessage();
  const base = '/prescriptions/' + id;
  const query = useQuery({ queryKey: ['review-context', id], queryFn: () => read<ReviewContext>(base + '/verification-context') });
  const decision = Form.useWatch('decision', form);
  const checks = Form.useWatch('checked', form) as number[] | undefined;
  const rx = query.data?.prescription;
  const verify = useMutation({
    mutationFn: (fields: { decision: string; reason?: string; checked?: number[] }) => api.patch(base + '/verify', {
      decision: fields.decision, reason: fields.reason,
      itemVerifications: rx?.items?.map((item) => ({ itemId: item.id, medicineId: item.medicineId, verified: fields.checked?.includes(item.id) ?? false })),
    }),
    onSuccess: saved,
  });
  return <section className="workflow-panel">
    {context}
    {query.error && <Alert type="error" showIcon message={errorText(query.error)} />}
    {rx && <>
      {rx.fileId != null && <Button onClick={() => void download(base + '/file', 'prescription').catch((error) => notice.error(errorText(error)))}>Download prescription</Button>}
      {rx.diagnosis && <p>{rx.diagnosis}</p>}
      {rx.notes && <p>{rx.notes}</p>}
      {[...(query.data?.allergyWarnings ?? []), ...(query.data?.scheduleWarnings ?? []), ...(query.data?.stockWarnings ?? [])].map((warning, i) => <Alert key={i} showIcon type="warning" message={warning} />)}
      {verify.error && <Alert showIcon type="error" message={errorText(verify.error)} />}
      <Form form={form} layout="vertical" onFinish={(values) => verify.mutate(values)}>
        <Form.Item name="decision" label="Decision" rules={[{ required: true }]}><Select options={[
          { value: 'APPROVED', label: 'Approve' }, { value: 'REJECTED', label: 'Reject' }, { value: 'CLARIFICATION_REQUESTED', label: 'Request clarification' },
        ]} /></Form.Item>
        {decision === 'APPROVED' && <Form.Item name="checked" label="Confirm reviewed medicine lines">
          <Checkbox.Group options={rx.items?.map((item) => ({ value: item.id, label: item.medicineName ?? item.medicineNameRaw ?? 'Medicine line ' + item.id }))} />
        </Form.Item>}
        <Form.Item name="reason" label="Reason" rules={[{ required: !!decision && decision !== 'APPROVED' }]}><Input.TextArea maxLength={2000} /></Form.Item>
        <Button type="primary" htmlType="submit" loading={verify.isPending} disabled={decision === 'APPROVED' && (!rx.items?.length || checks?.length !== rx.items.length)}>Save decision</Button>
      </Form>
    </>}
  </section>;
}

type Collection = { content: Row[] };
type OrderDraft = { patientId: number; prescriptionId?: number; confirmNow: boolean; items: { medicineId: number; quantity: number }[] };
export function OrderForm({ saved }: { saved: () => void }) {
  const [form] = Form.useForm<OrderDraft>();
  const patientId = Form.useWatch('patientId', form);
  const patients = useQuery({ queryKey: ['order-patients'], queryFn: () => read<Collection>('/patients', { size: 50 }) });
  const medicines = useQuery({ queryKey: ['order-medicines'], queryFn: () => read<Collection>('/medicines', { size: 100 }) });
  const rx = useQuery({
    queryKey: ['order-rx', patientId], enabled: !!patientId, queryFn: () => read<Row[]>('/prescriptions/patient/' + patientId + '/valid'),
  });
  const save = useMutation({ mutationFn: (values: OrderDraft) => api.post('/orders', values), onSuccess: saved });
  return <Form<OrderDraft> form={form} layout="vertical" initialValues={{ items: [{ quantity: 1 }], confirmNow: false }} onFinish={(values) => save.mutate(values)}>
    {save.error && <Alert showIcon type="error" message={errorText(save.error)} />}
    {(patients.error ?? medicines.error) && <Alert showIcon type="error" message={errorText(patients.error ?? medicines.error)} />}
    <Form.Item name="patientId" label="Patient" rules={[{ required: true }]}>
      <Select loading={patients.isFetching} showSearch optionFilterProp="label" onChange={() => form.setFieldValue('prescriptionId', undefined)}
        options={rowsFrom(patients.data).map((row) => ({ value: Number(row.id), label: [row.name, row.phone].filter(Boolean).join(' · ') }))} />
    </Form.Item>
    {patientId && <Form.Item name="prescriptionId" label="Approved prescription" extra={rx.error ? errorText(rx.error) : undefined}>
      <Select allowClear loading={rx.isFetching} options={rx.data?.map((row) => ({ value: Number(row.id), label: String(row.prescriptionNo) }))} />
    </Form.Item>}
    <Form.List name="items">
      {(fields, { add, remove }) => <>
        {fields.map(({ key, name }) => <Space key={key} className="order-line" align="start">
          <Form.Item name={[name, 'medicineId']} label="Medicine" rules={[{ required: true }]}>
            <Select showSearch optionFilterProp="label" loading={medicines.isFetching} options={rowsFrom(medicines.data).map((row) => ({ value: Number(row.id), label: [row.brandName, row.strength].filter(Boolean).join(' · ') }))} />
          </Form.Item>
          <Form.Item name={[name, 'quantity']} label="Quantity" rules={[{ required: true }]}><InputNumber min={1} precision={0} /></Form.Item>
          <Button type="text" className="remove-line" aria-label="Remove item" icon={<Trash2 size={16} />} disabled={fields.length === 1} onClick={() => remove(name)} />
        </Space>)}
        <Button type="dashed" icon={<Plus size={16} />} onClick={() => add({ quantity: 1 })}>Add medicine</Button>
      </>}
    </Form.List>
    <Form.Item className="order-confirm" name="confirmNow" valuePropName="checked"><Checkbox>Confirm order and reserve stock now</Checkbox></Form.Item>
    <Button type="primary" htmlType="submit" loading={save.isPending}>Create order</Button>
  </Form>;
}
