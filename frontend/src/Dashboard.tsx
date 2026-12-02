import { Alert, Button, Empty, Skeleton } from 'antd';
import { ArrowDownRight, ArrowRight, ArrowUpRight, CalendarDays, ClipboardCheck, Clock3, Headset, PackageCheck, PhoneCall, ShoppingBag, UsersRound } from 'lucide-react';
import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { errorText, read } from './api';
import { useAuth } from './auth';
import { display, rowsFrom, titleCase, type Row } from './record-data';

const metricCards = [
  { key: 'newLeads', label: 'New leads', icon: UsersRound, tone: 'teal', path: '/workspace/leads', permission: 'LEAD_VIEW' },
  { key: 'calls', label: 'Calls logged', icon: PhoneCall, tone: 'violet', path: '/workspace/calls', permission: 'CALL_VIEW' },
  { key: 'orders', label: 'Orders', icon: ShoppingBag, tone: 'blue', path: '/workspace/orders', permission: 'ORDER_VIEW' },
  { key: 'followUpsDue', label: 'Follow-ups due', icon: Clock3, tone: 'amber', path: '/workspace/callbacks', permission: 'FOLLOW_UP_VIEW' },
  { key: 'pendingPrescriptions', label: 'Prescriptions waiting', icon: ClipboardCheck, tone: 'teal', path: '/workspace/prescriptions', permission: 'PRESCRIPTION_VERIFY' },
  { key: 'lowStock', label: 'Low-stock items', icon: PackageCheck, tone: 'amber', path: '/workspace/stock', permission: 'INVENTORY_VIEW' },
  { key: 'present', label: 'Present today', icon: UsersRound, tone: 'teal', path: '/workspace/employees', permission: 'EMPLOYEE_VIEW' },
  { key: 'collected', label: 'Collected', icon: ShoppingBag, tone: 'blue', path: '/workspace/orders', permission: 'ORDER_VIEW' },
];

const quickLinks = [
  { label: 'View leads', path: '/workspace/leads', icon: UsersRound, tone: 'teal', permission: 'LEAD_VIEW' },
  { label: 'My calls', path: '/workspace/calls', icon: Headset, tone: 'violet', permission: 'CALL_VIEW' },
  { label: 'Open orders', path: '/workspace/orders', icon: ShoppingBag, tone: 'blue', permission: 'ORDER_VIEW' },
  { label: 'View my tasks', path: '/workspace/tasks', icon: ClipboardCheck, tone: 'amber', permission: 'TASK_VIEW' },
];

type Metrics = Record<string, number>;
type DashboardResponse = { date: string; role: string; metrics: Metrics };

export function Dashboard() {
  const { user } = useAuth();
  const has = (permission: string) => user?.permissions.includes(permission) ?? false;
  const canViewMis = has('MIS_VIEW');
  const query = useQuery({ queryKey: ['dashboard'], enabled: canViewMis, queryFn: () => read<DashboardResponse>('/reports/dashboard') });
  const announcements = useQuery({ queryKey: ['dashboard', 'announcements'], enabled: has('ANNOUNCEMENT_VIEW'), queryFn: () => read<Row[]>('/announcements', { page: 0, size: 4 }) });
  const tasks = useQuery({ queryKey: ['dashboard', 'tasks'], enabled: has('TASK_VIEW'), queryFn: () => read<{ content: Row[] }>('/tasks', { size: 5 }) });
  const metrics = query.data?.metrics ?? {};
  const cards = metricCards.filter((card) => metrics[card.key] !== undefined).slice(0, 4);
  const activity = [['calls', 'Calls'], ['newLeads', 'Leads'], ['followUpsDone', 'Follow-ups'], ['orders', 'Orders'], ['dealsWon', 'Deals']]
    .filter(([key]) => metrics[key] != null).map(([key, label]) => ({ label, value: metrics[key] }));
  const date = new Intl.DateTimeFormat('en-IN', { weekday: 'short', day: 'numeric', month: 'long', year: 'numeric' }).format(new Date());
  return <>
    <header className="page-header dashboard-header">
      <div><div className="eyebrow">WORKSPACE OVERVIEW</div><h1>Good to see you, {user?.name.split(' ')[0]}</h1><p className="muted">Here’s what’s happening across your workspace today.</p></div>
      <div className="date-chip"><CalendarDays size={17} />{date}</div>
    </header>
    {query.error && <Alert type="error" showIcon message={errorText(query.error)} action={<Button onClick={() => void query.refetch()}>Retry</Button>} />}
    {query.isLoading ? <Skeleton active paragraph={{ rows: 3 }} /> : cards.length > 0 && <div className="metric-grid">
      {cards.map(({ key, label, icon: Icon, tone, path, permission }) => <section className="panel metric" key={key}>
        <div className="metric-top"><span className={'tile-icon ' + tone}><Icon size={20} /></span>{has(permission) && <Link aria-label={label} to={path}><ArrowUpRight size={17} /></Link>}</div>
        <p>{label}</p><strong>{display(metrics[key], key === 'collected' ? 'total' : key)}</strong>
      </section>)}
    </div>}
    <div className="dashboard-grid">
      <section className="panel activity">
        <div className="panel-heading"><div><h2>Today’s activity</h2><p className="muted">Operational activity for your role</p></div><div className="period-label">Today</div></div>
        {activity.length ? <ResponsiveContainer width="100%" height={235}><BarChart data={activity} margin={{ top: 12, left: -20, right: 12 }}>
          <CartesianGrid strokeDasharray="4 5" vertical={false} stroke="var(--border)" />
          <XAxis dataKey="label" axisLine={false} tickLine={false} tick={{ fill: 'var(--muted)', fontSize: 12 }} />
          <YAxis allowDecimals={false} axisLine={false} tickLine={false} tick={{ fill: 'var(--muted)', fontSize: 12 }} />
          <Tooltip cursor={{ fill: 'var(--subtle)' }} contentStyle={{ background: 'var(--surface)', borderColor: 'var(--border)', borderRadius: 8 }} />
          <Bar dataKey="value" fill="var(--accent)" radius={[5, 5, 0, 0]} maxBarSize={48} name="Count" />
        </BarChart></ResponsiveContainer> : <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description={canViewMis ? 'No activity metrics available' : 'No activity dashboard is assigned to this role'} />}
      </section>
      <section className="panel quick-links">
        <div className="panel-heading"><div><h2>Quick access</h2><p className="muted">Go straight to your work</p></div><ArrowDownRight size={18} /></div>
        {quickLinks.filter((link) => has(link.permission)).map(({ label, path, icon: Icon, tone }) =>
          <Link className="quick-link" key={path} to={path}><span className={'tile-icon ' + tone}><Icon size={17} /></span><span>{label}</span><ArrowRight size={15} /></Link>)}
      </section>
    </div>
    <div className="dashboard-grid bottom-grid">
      {has('TASK_VIEW') && <section className="panel"><div className="panel-heading"><h2>Recent tasks</h2><Link to="/workspace/tasks">View all</Link></div>
        {tasks.isLoading ? <Skeleton active paragraph={{ rows: 2 }} /> : tasks.isError ? <Alert type="error" message={errorText(tasks.error)} /> : rowsFrom(tasks.data).length ?
          rowsFrom(tasks.data).map((row) => <div className="summary-row" key={String(row.id)}><span>{display(row.title)}</span><span className="muted">{titleCase(String(row.status ?? ''))}</span></div>)
          : <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="No tasks to show" />}
      </section>}
      {has('ANNOUNCEMENT_VIEW') && <section className="panel"><div className="panel-heading"><h2>Announcements</h2><Link to="/workspace/announcements">View all</Link></div>
        {announcements.isLoading ? <Skeleton active paragraph={{ rows: 2 }} /> : announcements.isError ? <Alert type="error" message={errorText(announcements.error)} /> : rowsFrom(announcements.data).length ?
          rowsFrom(announcements.data).map((row) => <div className="summary-row" key={String(row.id)}><span>{display(row.title)}</span></div>)
          : <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="No announcements" />}
      </section>}
    </div>
  </>;
}
