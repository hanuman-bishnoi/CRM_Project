import { createContext, useContext, useEffect, useState, type ReactNode } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { api, authRequest, read, refreshSession, setToken, type LoginResult, type User } from './api';

type Session = {
  user?: User;
  loading: boolean;
  changeRequired: boolean;
  accept: (result: LoginResult) => Promise<void>;
  signOut: () => Promise<void>;
};

const Auth = createContext<Session | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<User>();
  const [loading, setLoading] = useState(true);
  const [changeRequired, setChangeRequired] = useState(false);
  const client = useQueryClient();

  useEffect(() => {
    let mounted = true;
    const clear = () => {
      setUser(undefined);
      setChangeRequired(false);
      client.clear();
    };
    window.addEventListener('crm-session-expired', clear);
    refreshSession().then(() => read<User>('/auth/me')).then((profile) => {
      if (mounted) setUser(profile);
    }).catch(() => {}).finally(() => {
      if (mounted) setLoading(false);
    });
    return () => {
      mounted = false;
      window.removeEventListener('crm-session-expired', clear);
    };
  }, [client]);

  async function accept(result: LoginResult) {
    if (!result.accessToken) throw new Error('The server did not return an access token.');
    setToken(result.accessToken);
    setChangeRequired(result.mustChangePassword);
    if (!result.mustChangePassword) setUser(await read<User>('/auth/me'));
  }

  async function signOut() {
    try {
      await api.post('/auth/logout');
    } finally {
      setToken();
      setUser(undefined);
      setChangeRequired(false);
      client.clear();
    }
  }

  return <Auth.Provider value={{ user, loading, changeRequired, accept, signOut }}>{children}</Auth.Provider>;
}

export function useAuth() {
  const session = useContext(Auth);
  if (!session) throw new Error('AuthProvider is required');
  return session;
}

export const login = (fields: { identifier: string; password: string; rememberMe: boolean }) =>
  authRequest<LoginResult>('/auth/login', fields);
