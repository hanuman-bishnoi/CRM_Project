import { Alert, Button, Checkbox, Input } from 'antd';
import { ArrowLeft, ArrowRight, Building2, ShieldCheck, Workflow } from 'lucide-react';
import { Controller, useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { useState } from 'react';
import { api, authRequest, errorText, type LoginResult } from './api';
import { login, useAuth } from './auth';

const schema = z.object({
  identifier: z.string().trim().min(1, 'Enter your email address or phone number.'),
  password: z.string().min(8, 'Enter at least 8 characters.'),
  rememberMe: z.boolean(),
});

export function Login() {
  const form = useForm<z.infer<typeof schema>>({ resolver: zodResolver(schema), defaultValues: { identifier: '', password: '', rememberMe: false } });
  const { accept, changeRequired, signOut, user } = useAuth();
  const route = useLocation();
  const navigate = useNavigate();
  const mode = changeRequired || user?.mustChangePassword ? 'change' : route.pathname.endsWith('/forgot-password') ? 'forgot' : route.pathname.endsWith('/reset-password') ? 'reset' : 'login';
  const [challenge, setChallenge] = useState('');
  const [error, setError] = useState('');
  const [success, setSuccess] = useState('');
  const [busy, setBusy] = useState(false);
  const [single, setSingle] = useState('');
  const [updated, setUpdated] = useState('');
  const [confirmation, setConfirmation] = useState('');

  async function submit(operation: () => Promise<void>) {
    setError('');
    setSuccess('');
    setBusy(true);
    try { await operation(); } catch (failure) { setError(errorText(failure)); } finally { setBusy(false); }
  }

  const submitLogin = form.handleSubmit((values) => submit(async () => {
    const { data } = await login(values);
    if (data.twoFactorRequired && data.challengeToken) setChallenge(data.challengeToken);
    else await accept(data);
  }));

  const otherMode = (event: React.FormEvent) => {
    event.preventDefault();
    void submit(async () => {
      if (mode === 'forgot') {
        await authRequest('/auth/forgot-password', { identifier: single.trim() });
        setSuccess('If an account matches, you’ll receive reset instructions.');
      } else if (challenge && mode === 'login') {
        const { data } = await authRequest<LoginResult>('/auth/2fa/verify', { challengeToken: challenge, code: single.trim() });
        await accept(data);
      } else {
        if (updated !== confirmation) throw new Error('The new passwords must match.');
        if (mode === 'change') {
          await api.post('/auth/change-password', { currentPassword: single, newPassword: updated });
          await signOut();
        } else {
          await authRequest('/auth/reset-password', { token: new URLSearchParams(route.search).get('token') ?? '', newPassword: updated });
        }
        navigate('/login');
        setSuccess('Password updated. Sign in with your new password.');
      }
    });
  };

  const title = mode === 'forgot' ? 'Reset your password' : mode === 'reset' ? 'Choose a new password' : mode === 'change' ? 'Change your password' : challenge ? 'Verify your identity' : 'Sign in to your workspace';
  return <main className="login-layout">
    <aside className="login-story">
      <div className="login-brand"><span className="brand-mark"><Workflow size={21} /></span> CRM Workspace</div>
      <div className="story-content">
        <div className="story-icon"><Building2 size={30} /></div>
        <h2>One workspace for your entire team.</h2>
        <p>Manage sales, customer calls, pharmacy operations, and employee workflows in one place.</p>
      </div>
      <div className="story-footer"><ShieldCheck size={17} /> Secure staff access</div>
    </aside>
    <section className="login-form-wrap">
      <div className="login-form">
        <h1>{title}</h1>
        <p className="muted">{mode === 'login' && !challenge ? 'Use your work email or phone number to continue.' : mode === 'change' ? 'Set a new password before opening your workspace.' : 'Follow the steps below to continue.'}</p>
        {error && <Alert type="error" showIcon message={error} />}
        {success && <Alert type="success" showIcon message={success} />}
        {mode === 'login' && !challenge ? <form onSubmit={submitLogin}>
          <label htmlFor="identifier">Work email or phone</label>
          <Controller name="identifier" control={form.control} render={({ field }) => <Input {...field} id="identifier" autoComplete="username" size="large" placeholder="name@company.com" status={form.formState.errors.identifier ? 'error' : undefined} />} />
          {form.formState.errors.identifier && <div className="field-error">{form.formState.errors.identifier.message}</div>}
          <label htmlFor="password">Password</label>
          <Controller name="password" control={form.control} render={({ field }) => <Input.Password {...field} id="password" size="large" autoComplete="current-password" status={form.formState.errors.password ? 'error' : undefined} />} />
          {form.formState.errors.password && <div className="field-error">{form.formState.errors.password.message}</div>}
          <div className="login-options">
            <Controller name="rememberMe" control={form.control} render={({ field }) => <Checkbox checked={field.value} onChange={(e) => field.onChange(e.target.checked)}>Remember me</Checkbox>} />
            <Link to="/forgot-password" onClick={() => { setError(''); setSuccess(''); }}>Forgot password?</Link>
          </div>
          <Button type="primary" htmlType="submit" size="large" loading={busy} block>Sign in <ArrowRight size={16} /></Button>
        </form> : <form onSubmit={otherMode}>
          {(mode !== 'reset') && <>
            <label htmlFor="session-value">{mode === 'forgot' ? 'Work email or phone' : mode === 'change' ? 'Current password' : 'Authenticator or backup code'}</label>
            <Input id="session-value" size="large" type={mode === 'change' ? 'password' : 'text'} value={single} onChange={(e) => setSingle(e.target.value)} required />
          </>}
          {(mode === 'reset' || mode === 'change') && <>
            <label htmlFor="new-password">New password</label>
            <Input.Password id="new-password" size="large" value={updated} onChange={(e) => setUpdated(e.target.value)} minLength={8} required />
            <label htmlFor="confirm-password">Confirm password</label>
            <Input.Password id="confirm-password" size="large" value={confirmation} onChange={(e) => setConfirmation(e.target.value)} minLength={8} required />
          </>}
          <Button className="secondary-submit" type="primary" htmlType="submit" size="large" loading={busy} block>{mode === 'forgot' ? 'Send reset instructions' : mode === 'login' ? 'Verify code' : 'Update password'}</Button>
          <Button type="link" icon={<ArrowLeft size={16} />} onClick={() => { setError(''); setSuccess(''); setSingle(''); setChallenge(''); if (mode === 'change') void signOut().catch(() => {}); navigate('/login'); }}>Back to sign in</Button>
        </form>}
      </div>
    </section>
  </main>;
}
