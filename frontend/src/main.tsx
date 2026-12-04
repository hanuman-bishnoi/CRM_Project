import { createRoot } from 'react-dom/client';
import { lazy, Suspense, useEffect, useState } from 'react';
import { Alert, Avatar, Badge, Button, ConfigProvider, Drawer, Dropdown, Input, Modal, Result, Spin, Table, Tabs, Tag, theme } from 'antd';
import { Bell, ChartNoAxesCombined, ChevronDown, ChevronLeft, ChevronRight, ClipboardList, Command, LayoutDashboard, LogOut, Menu, MessageSquare, Moon, Search, Sun, Workflow } from 'lucide-react';
import { QueryClient, QueryClientProvider, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { BrowserRouter, Link, NavLink, Navigate, Outlet, Route, Routes, useLocation, useParams } from 'react-router-dom';
import { AuthProvider, useAuth } from './auth';
import { api, errorText, read } from './api';
import { groups, screens, type Screen } from './catalog';
import { blueprintScreens } from './blueprint';
import { CallProvider } from './Calls';
import { Login } from './Login';
import '@fontsource/inter/400.css';
import '@fontsource/inter/500.css';
import '@fontsource/inter/600.css';
import '@fontsource/jetbrains-mono/400.css';
import './styles.css';

type Mode = 'light' | 'dark' | 'system';
const Dashboard = lazy(() => import('./Dashboard').then((module) => ({ default: module.Dashboard })));
const Chat = lazy(() => import('./Chat').then((module) => ({ default: module.Chat })));
const Mis = lazy(() => import('./Mis').then((module) => ({ default: module.Mis })));
const Profile = lazy(() => import('./Profile').then((module) => ({ default: module.Profile })));
const Resources = lazy(() => import('./Resources').then((module) => ({ default: module.Resources })));
const LeadImport = lazy(() => import('./LeadImport').then((module) => ({ default: module.LeadImport })));
const LeadDuplicates = lazy(() => import('./LeadDuplicates').then((module) => ({ default: module.LeadDuplicates })));
const PatientUpload = lazy(() => import('./PatientUpload').then((module) => ({ default: module.PatientUpload })));
const LeadBoard = lazy(() => import('./Kanban').then((module) => ({ default: module.LeadBoard })));
const SalesBoard = lazy(() => import('./Kanban').then((module) => ({ default: module.SalesBoard })));
const notifications: Screen = {
  slug: 'notifications', title: 'Notifications', permission: 'NOTIFICATION_VIEW', endpoint: '/notifications',
  columns: [['title', 'Notification'], ['type', 'Type'], ['createdAt', 'Received'], ['readAt', 'Read']],
};

function InitialPage() {
  const { loading, user, changeRequired } = useAuth();
  const { pathname } = useLocation();
  if (loading) return <div className="full-spinner"><Spin size="large" /></div>;
  if (user && !changeRequired && !user.mustChangePassword) return <Navigate to="/" replace />;
  return <Login key={pathname} />;
}

function Shell({ mode, onMode }: { mode: Mode; onMode: (mode: Mode) => void }) {
  const { user, loading, signOut, changeRequired } = useAuth();
  const location = useLocation();
  const [open, setOpen] = useState(false);
  const [collapsed, setCollapsed] = useState(false);
  const [searchOpen, setSearchOpen] = useState(false);
  const [search, setSearch] = useState('');
  const [offline, setOffline] = useState(!navigator.onLine);
  const allowed = user?.permissions ?? [];
  const notificationsAllowed = allowed.includes('NOTIFICATION_VIEW');
  const unread = useQuery({ queryKey: ['unread'], enabled: notificationsAllowed, queryFn: () => read<{ message?: string }>('/notifications/unread-count'), refetchInterval: 60000 });
  const active = screens.find((screen) => location.pathname === '/workspace/' + screen.slug);

  useEffect(() => {
    const key = (event: KeyboardEvent) => {
      if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault();
        setSearchOpen((value) => !value);
      }
    };
    const connectivity = () => setOffline(!navigator.onLine);
    window.addEventListener('keydown', key);
    window.addEventListener('online', connectivity);
    window.addEventListener('offline', connectivity);
    return () => {
      window.removeEventListener('keydown', key);
      window.removeEventListener('online', connectivity);
      window.removeEventListener('offline', connectivity);
    };
  }, []);

  if (loading) return <div className="full-spinner"><Spin size="large" /></div>;
  if (!user || changeRequired || user.mustChangePassword) return <Navigate to="/login" replace />;
  const links = <>
    <NavLink to="/" end onClick={() => setOpen(false)}><LayoutDashboard size={18} /><span>Overview</span></NavLink>
    {allowed.includes('MIS_VIEW') && <NavLink to="/reports/daily-mis" onClick={() => setOpen(false)}><ChartNoAxesCombined size={17} /><span>Daily MIS</span></NavLink>}
    {groups.map(({ title, icon: Icon, screens: items }) => {
      const visible = items.filter((item) => allowed.includes(item.permission));
      return visible.length > 0 && <section className="nav-group" key={title}>
        <h2><Icon size={14} /><span>{title}</span></h2>
        {visible.map((screen) => <NavLink key={screen.slug} to={'/workspace/' + screen.slug} title={screen.title} onClick={() => setOpen(false)}>
          <Icon size={16} /><span>{screen.title}</span></NavLink>)}
      </section>;
    })}
  </>;
  const initials = user.name.trim().split(/\s+/).slice(0, 2).map((part) => part[0]).join('');
  const filtered = screens.filter((screen) => allowed.includes(screen.permission) && screen.title.toLowerCase().includes(search.toLowerCase())).slice(0, 12);
  return <div className={'layout' + (collapsed ? ' collapsed' : '')}>
    <aside className="sidebar">
      <Link className="brand" to="/"><span className="brand-mark"><Workflow size={19} /></span><span><strong>CRM Workspace</strong><small>{user.tenantName}</small></span></Link>
      <nav aria-label="Workspace">{links}</nav>
      <button className="collapse-control" aria-label={collapsed ? 'Expand sidebar' : 'Collapse sidebar'} onClick={() => setCollapsed(!collapsed)}>{collapsed ? <ChevronRight size={17} /> : <ChevronLeft size={17} />}<span>Collapse sidebar</span></button>
    </aside>
    <Drawer title="Workspace" placement="left" open={open} onClose={() => setOpen(false)} width={272}><nav className="mobile-nav" aria-label="Workspace">{links}</nav></Drawer>
    <div className="body-layout">
      <header className="topbar">
        <div className="top-left"><Button className="mobile-menu" type="text" aria-label="Open navigation" icon={<Menu size={21} />} onClick={() => setOpen(true)} /><span>Workspace</span><ChevronRight size={14} /><strong>{active?.title ?? ({ '/screens': 'Screen index', '/notifications': 'Notifications', '/reports/daily-mis': 'Daily MIS', '/profile': 'My profile' })[location.pathname] ?? 'Overview'}</strong></div>
        <div className="top-actions">
          <Button className="search-trigger" icon={<Search size={17} />} onClick={() => { setSearch(''); setSearchOpen(true); }}><span>Find a screen</span><kbd><Command size={12} /> K</kbd></Button>
          <Dropdown trigger={['click']} menu={{ selectable: true, selectedKeys: [mode], onClick: (event) => onMode(event.key as Mode), items: [{ key: 'light', label: 'Light' }, { key: 'dark', label: 'Dark' }, { key: 'system', label: 'System' }] }}>
            <Button type="text" className="icon-button" aria-label="Appearance" icon={mode === 'dark' ? <Moon size={19} /> : <Sun size={19} />} />
          </Dropdown>
          {notificationsAllowed && <Link className="icon-button notification-link" to="/notifications" aria-label="Notifications"><Badge count={Number(unread.data?.message) || 0} size="small"><Bell size={19} /></Badge></Link>}
          <Dropdown trigger={['click']} menu={{ items: [{ key: 'profile', label: <Link to="/profile">My profile</Link> }, { key: 'screens', label: <Link to="/screens">Screen index</Link> }, { key: 'logout', icon: <LogOut size={16} />, label: 'Sign out', onClick: () => void signOut().catch(() => {}) }] }}>
            <button className="profile" aria-label="Account menu"><Avatar size={33}>{initials}</Avatar><span><strong>{user.name}</strong><small>{user.roleName}</small></span><ChevronDown size={14} /></button>
          </Dropdown>
        </div>
      </header>
      <main className="content">
        {offline && <Alert type="warning" message="You’re offline. Changes require a connection." showIcon />}
        <CallProvider key={user.id}><Suspense fallback={<Spin />}><Outlet /></Suspense></CallProvider>
      </main>
    </div>
    <nav className="bottom-nav" aria-label="Mobile shortcuts">
      <NavLink to="/" end><LayoutDashboard size={18} />Home</NavLink>
      {allowed.includes('TASK_VIEW') && <NavLink to="/workspace/tasks"><ClipboardList size={18} />Tasks</NavLink>}
      {allowed.includes('CHAT_VIEW') && <NavLink to="/workspace/chat"><MessageSquare size={18} />Chat</NavLink>}
      {notificationsAllowed && <NavLink to="/notifications"><Bell size={18} />Alerts</NavLink>}
      <button aria-label="Open workspace menu" onClick={() => setOpen(true)}><Menu size={18} />Menu</button>
    </nav>
    <Modal open={searchOpen} title="Find a screen" footer={null} onCancel={() => setSearchOpen(false)} destroyOnClose>
      <Input value={search} onChange={(event) => setSearch(event.target.value)} placeholder="Search accessible screens" prefix={<Search size={16} />} autoFocus />
      <div className="search-results">{filtered.map((screen) => <Link key={screen.slug} to={'/workspace/' + screen.slug} onClick={() => setSearchOpen(false)}>{screen.title}<ChevronRight size={16} /></Link>)}{!filtered.length && <p className="muted">No matching screens</p>}</div>
    </Modal>
  </div>;
}

function AccessDenied() {
  return <Result status="403" title="Access denied" subTitle="Your role doesn’t have access to this page." extra={<Link to="/">Back to overview</Link>} />;
}

function ResourceRoute() {
  const { slug } = useParams();
  const { user } = useAuth();
  const screen = screens.find((entry) => entry.slug === slug);
  if (!screen) return <Result status="404" title="Page not found" extra={<Link to="/">Back to overview</Link>} />;
  if (!user?.permissions.includes(screen.permission)) return <AccessDenied />;
  return screen.slug === 'chat' ? <Chat /> : <Resources key={screen.slug} screen={screen} />;
}

function ScreenIndex() {
  const { user } = useAuth();
  const available = new Set(['AU-01', 'AU-02', 'AU-03', 'AU-04', 'AU-08', 'AU-09', 'AU-11', 'SH-01', 'SH-02', 'SH-03', 'SH-07']);
  const partial = new Set(['AU-05', 'AU-06', 'SH-04', 'SH-06', 'SH-08', 'SH-10', 'LD-03', 'LD-04', 'TC-02', 'TC-03', 'TC-05', 'TC-06', 'TC-12', 'TC-13', 'TC-15', 'HR-06', 'TK-02']);
  const leadTools: Record<string, { path: string; permission: string }> = Object.fromEntries([
    ['LD-02', { path: '/leads/board', permission: 'LEAD_VIEW' }],
    ...['LD-08', 'LD-09', 'LD-10', 'LD-11', 'LD-12'].map((id) => [id, { path: '/leads/import', permission: 'LEAD_IMPORT' }]),
    ...['LD-13', 'LD-14'].map((id) => [id, { path: '/leads/duplicates', permission: 'LEAD_MERGE' }]),
    ['LD-21', { path: '/workspace/leads', permission: 'LEAD_EXPORT' }],
    ['SL-05', { path: '/sales/board', permission: 'PIPELINE_VIEW' }],
  ]);
  return <><header className="page-header"><div><h1>Screen index</h1><p className="muted">Screens available to your role</p></div></header>
    <div className="panel">
      <Tabs items={[
        { key: 'workspace', label: 'Workspace', children: <div className="index-list"><Link to="/">Overview</Link><Link to="/profile"><Tag>SH-08</Tag>My profile</Link>{user?.permissions.includes('MIS_VIEW') && <Link to="/reports/daily-mis">Daily MIS</Link>}{screens.filter((screen) => user?.permissions.includes(screen.permission)).map((screen) => <Link key={screen.slug} to={'/workspace/' + screen.slug}>{screen.id && <Tag>{screen.id}</Tag>}{screen.title}<ChevronRight size={16} /></Link>)}</div> },
        { key: 'blueprint', label: 'Blueprint coverage', children: <Table rowKey="id" pagination={{ pageSize: 15, showSizeChanger: false }} scroll={{ x: 430 }}
          dataSource={blueprintScreens.map(([id, title]) => ({ id, title, screen: screens.find((screen) => screen.id === id) }))}
          columns={[
            { title: 'Screen ID', dataIndex: 'id' },
            { title: 'Screen', render: (_, row) => {
              const tool = leadTools[row.id];
              if (tool && user?.permissions.includes(tool.permission)) return <Link to={tool.path}>{row.title}</Link>;
              return row.screen && user?.permissions.includes(row.screen.permission) ? <Link to={'/workspace/' + row.screen.slug}>{row.title}</Link> : row.title;
            } },
            { title: 'Coverage', render: (_, row) => available.has(row.id) || leadTools[row.id] ? <Tag color="green">Available</Tag> :
              row.screen || partial.has(row.id) || row.id.startsWith('DB-') ? <Tag color="gold">Partial</Tag> : <Tag>Pending</Tag> },
          ]} /> },
      ]} />
    </div>
  </>;
}

function MisRoute() {
  return useAuth().user?.permissions.includes('MIS_VIEW') ? <Mis /> : <AccessDenied />;
}

function LeadToolRoute({ type }: { type: 'import' | 'duplicates' }) {
  const { user } = useAuth();
  if (type === 'import') return user?.permissions.includes('LEAD_IMPORT') ? <LeadImport /> : <AccessDenied />;
  return user?.permissions.includes('LEAD_MERGE') ? <LeadDuplicates /> : <AccessDenied />;
}

function BoardRoute({ type }: { type: 'lead' | 'sales' }) {
  const { user } = useAuth();
  if (type === 'lead') return user?.permissions.includes('LEAD_VIEW') ? <LeadBoard /> : <AccessDenied />;
  return user?.permissions.includes('PIPELINE_VIEW') ? <SalesBoard /> : <AccessDenied />;
}

function NotificationsRoute() {
  const { user } = useAuth();
  const [filter, setFilter] = useState('all');
  const cache = useQueryClient();
  const mark = useMutation({
    mutationFn: () => api.patch('/notifications/read-all'),
    onSuccess: async () => {
      await cache.invalidateQueries({ queryKey: ['resource', 'notifications'] });
      await cache.invalidateQueries({ queryKey: ['unread'] });
    },
  });
  if (!user?.permissions.includes('NOTIFICATION_VIEW')) return <AccessDenied />;
  return <><div className="actions notification-controls">
    {['all', 'unread', 'mentions'].map((value) => <Button type={value === filter ? 'primary' : 'default'} key={value} onClick={() => setFilter(value)}>{value[0].toUpperCase() + value.slice(1)}</Button>)}
    <Button loading={mark.isPending} onClick={() => mark.mutate()}>Mark all read</Button>
  </div>
    {mark.error && <Alert showIcon type="error" message={errorText(mark.error)} />}
    <Resources key={filter} screen={{ ...notifications, params: { filter } }} />
  </>;
}

function App() {
  const [mode, setMode] = useState<Mode>('system');
  const preference = window.matchMedia('(prefers-color-scheme: dark)');
  const [systemDark, setSystemDark] = useState(preference.matches);
  useEffect(() => {
    const match = window.matchMedia('(prefers-color-scheme: dark)');
    const change = (event: MediaQueryListEvent) => setSystemDark(event.matches);
    match.addEventListener('change', change);
    return () => match.removeEventListener('change', change);
  }, []);
  const dark = mode === 'dark' || (mode === 'system' && systemDark);
  useEffect(() => { document.documentElement.dataset.theme = dark ? 'dark' : 'light'; }, [dark]);
  return <ConfigProvider theme={{ algorithm: dark ? theme.darkAlgorithm : theme.defaultAlgorithm, token: { colorPrimary: dark ? '#2dd4bf' : '#0f766e', borderRadius: 8, fontFamily: 'Inter, system-ui, sans-serif' } }}>
    <Routes>
      <Route path="/login" element={<InitialPage />} />
      <Route path="/forgot-password" element={<InitialPage />} />
      <Route path="/reset-password" element={<InitialPage />} />
      <Route path="/submit-prescription" element={<Suspense fallback={<Spin />}><PatientUpload /></Suspense>} />
      <Route element={<Shell mode={mode} onMode={setMode} />}>
        <Route index element={<Dashboard />} />
        <Route path="/profile" element={<Profile />} />
        <Route path="/reports/daily-mis" element={<MisRoute />} />
        <Route path="/leads/import" element={<LeadToolRoute type="import" />} />
        <Route path="/leads/duplicates" element={<LeadToolRoute type="duplicates" />} />
        <Route path="/leads/board" element={<BoardRoute type="lead" />} />
        <Route path="/sales/board" element={<BoardRoute type="sales" />} />
        <Route path="/workspace/:slug" element={<ResourceRoute />} />
        <Route path="/notifications" element={<NotificationsRoute />} />
        <Route path="/screens" element={<ScreenIndex />} />
        <Route path="*" element={<Result status="404" title="Page not found" extra={<Link to="/">Back to overview</Link>} />} />
      </Route>
    </Routes>
  </ConfigProvider>;
}

const query = new QueryClient({ defaultOptions: { queries: { retry: false, staleTime: 15000 } } });
createRoot(document.getElementById('root')!).render(<QueryClientProvider client={query}><BrowserRouter><AuthProvider><App /></AuthProvider></BrowserRouter></QueryClientProvider>);
if (import.meta.env.PROD && 'serviceWorker' in navigator) {
  window.addEventListener('load', () => { void navigator.serviceWorker.register('/sw.js').catch(() => {}); });
}
