import axios, { type AxiosError, type InternalAxiosRequestConfig } from 'axios';

/**
 * WB1: the access token lives only in this module's memory. The refresh token is an HttpOnly cookie
 * the server sets for requests marked `X-Client: web`; page scripts never see it.
 */
let accessToken: string | null = null;

export const getAccessToken = () => accessToken;
export const setAccessToken = (token: string | null) => {
  accessToken = token;
};

/** Keys older builds kept in localStorage. Removed on first load (see AuthContext). */
export const LEGACY_STORAGE_KEYS = ['accessToken', 'refreshToken', 'role', 'userType', 'societyId', 'flatId'];

export interface TokenResponse {
  accessToken: string;
  refreshToken?: string | null;
  role: string;
  userType: string;
  societyId: string;
}

const api = axios.create({
  baseURL: '/api/v1',
  headers: {
    'Content-Type': 'application/json',
    'X-Client': 'web',
  },
});

api.interceptors.request.use((config) => {
  if (accessToken) {
    config.headers.Authorization = `Bearer ${accessToken}`;
  }
  return config;
});

// One refresh at a time: requests that fail together share it.
let refreshing: Promise<TokenResponse> | null = null;

/** Trades the refresh cookie for a new access token (the cookie is rotated by the server). */
export const refreshSession = (): Promise<TokenResponse> => {
  if (!refreshing) {
    refreshing = axios
      // An empty JSON body: the token comes from the cookie. (A null body would go out as a form.)
      .post<TokenResponse>('/api/v1/auth/refresh', {}, { headers: { 'X-Client': 'web' } })
      .then((res) => {
        setAccessToken(res.data.accessToken);
        return res.data;
      })
      .finally(() => {
        refreshing = null;
      });
  }
  return refreshing;
};

type RetryConfig = InternalAxiosRequestConfig & { _retry?: boolean };

const NO_REFRESH = ['/auth/login', '/auth/otp/login', '/auth/refresh'];

/** Called when the session cannot be renewed; AuthContext sets it to sign the user out. */
let onSessionExpired: () => void = () => {};
export const setOnSessionExpired = (fn: () => void) => {
  onSessionExpired = fn;
};

api.interceptors.response.use(
  (response) => response,
  async (error: AxiosError) => {
    const original = error.config as RetryConfig | undefined;
    if (error.response?.status === 401 && original && !original._retry && !NO_REFRESH.includes(original.url ?? '')) {
      original._retry = true;
      try {
        await refreshSession();
        return api(original);
      } catch {
        setAccessToken(null);
        onSessionExpired();
      }
    }
    return Promise.reject(error);
  },
);

export default api;
