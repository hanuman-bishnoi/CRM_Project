import axios, { AxiosError } from 'axios';

export type User = {
  id: number;
  name: string;
  email: string;
  roleCode: string;
  roleName: string;
  tenantName: string;
  mustChangePassword: boolean;
  permissions: string[];
};

export type LoginResult = {
  accessToken?: string;
  twoFactorRequired: boolean;
  challengeToken?: string;
  mustChangePassword: boolean;
};

type ApiFailure = { error?: string; message?: string; fields?: Record<string, string> };
const transport = axios.create({ baseURL: '/api/v1', withCredentials: true, timeout: 15000 });
export const api = axios.create({ baseURL: '/api/v1', withCredentials: true, timeout: 15000 });
let token: string | undefined;
let refresh: Promise<string> | undefined;
let sessionGeneration = 0;

export function setToken(value?: string) {
  sessionGeneration++;
  token = value;
}

export const accessToken = () => token;

export function refreshSession() {
  if (!refresh) {
    const generation = sessionGeneration;
    refresh = transport.post<LoginResult>('/auth/refresh').then(({ data }) => {
      if (!data.accessToken || generation !== sessionGeneration) throw new Error('Session changed');
      token = data.accessToken;
      return token;
    }).finally(() => { refresh = undefined; });
  }
  return refresh;
}

api.interceptors.request.use((config) => {
  if (token) config.headers.Authorization = 'Bearer ' + token;
  return config;
});

api.interceptors.response.use(undefined, async (error: AxiosError) => {
  const config = error.config;
  if (error.response?.status !== 401 || !token || !config || config.headers.has('X-CRM-Retry')) throw error;
  try {
    // Another request may already have refreshed the expired token.
    if (config.headers.Authorization === 'Bearer ' + token) await refreshSession();
  } catch {
    setToken();
    window.dispatchEvent(new Event('crm-session-expired'));
    throw error;
  }
  config.headers.set('X-CRM-Retry', '1');
  return api.request(config);
});

export const authRequest = <T,>(path: string, body?: object) => transport.post<T>(path, body);
export const read = <T,>(path: string, params?: object) => api.get<T>(path, { params }).then((response) => response.data);

export function errorText(error: unknown) {
  if (axios.isAxiosError<ApiFailure>(error)) {
    const data = error.response?.data;
    const fieldErrors = data?.fields ? Object.values(data.fields) : [];
    return fieldErrors.length ? fieldErrors.join(' · ') : data?.message ?? (error.response ? 'The request failed.' : 'The CRM server is unavailable.');
  }
  return error instanceof Error ? error.message : 'The request failed.';
}

export async function download(path: string, fallbackName: string) {
  const response = await api.get<Blob>(path, { responseType: 'blob' });
  const disposition: string = response.headers['content-disposition'] ?? '';
  const encoded = disposition.match(/filename\*=UTF-8''([^;]+)/i)?.[1];
  const name = encoded ? decodeURIComponent(encoded) : disposition.match(/filename="?([^";]+)/i)?.[1]?.trim() ?? fallbackName;
  const url = URL.createObjectURL(response.data);
  const link = document.createElement('a');
  link.href = url;
  link.download = name;
  link.click();
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
}
