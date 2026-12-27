import axios from 'axios';
import { useAuthStore } from '../store/authStore';

const isRender = typeof window !== 'undefined' && window.location.hostname.endsWith('.onrender.com');
const API_BASE =
  import.meta.env.VITE_API_BASE_URL ||
  (isRender ? 'https://nexchat-78sr.onrender.com/api/v1' : '/api/v1');

export const api = axios.create({
  baseURL: API_BASE,
  withCredentials: true,
});

api.interceptors.request.use((config) => {
  const token = useAuthStore.getState().accessToken;
  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

let refreshingPromise: Promise<string | null> | null = null;

api.interceptors.response.use(
  (res) => res,
  async (error) => {
    const original = error.config;
    if (error.response?.status === 401 && !original?._retry && !original?.url?.includes('/auth/')) {
      original._retry = true;
      if (!refreshingPromise) {
        refreshingPromise = axios
          .post(`${API_BASE}/auth/refresh`, {}, { withCredentials: true })
          .then((r) => {
            useAuthStore.getState().setAuth(r.data.accessToken, r.data.user);
            return r.data.accessToken as string;
          })
          .catch(() => {
            useAuthStore.getState().clearAuth();
            return null;
          })
          .finally(() => {
            refreshingPromise = null;
          });
      }
      const newToken = await refreshingPromise;
      if (newToken) {
        original.headers.Authorization = `Bearer ${newToken}`;
        return api(original);
      }
    }
    return Promise.reject(error);
  }
);
