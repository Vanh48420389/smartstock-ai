import axios, { type AxiosError, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios';
import { useAuthStore } from '@/app/authStore';
import { ApiError, type ApiResponse, type FieldErrorDetail, type TokenResponse } from '@/shared/types/api';

interface RetryableRequestConfig extends InternalAxiosRequestConfig {
  _retry?: boolean;
}

const rawBaseUrl = import.meta.env.VITE_API_BASE_URL ?? '';
export const API_BASE_URL = rawBaseUrl.replace(/\/+$/, '');

export const authNavigation = {
  redirectToLogin(): void {
    if (typeof window !== 'undefined' && window.location.pathname !== '/login') {
      window.location.assign('/login');
    }
  },
};

export const axiosClient = axios.create({
  baseURL: API_BASE_URL,
  timeout: 30_000,
});

let refreshPromise: Promise<string> | null = null;

function isAuthBypassUrl(url?: string): boolean {
  if (!url) {
    return false;
  }
  return url.includes('/auth/login') || url.includes('/auth/refresh');
}

function defaultMessageForStatus(status?: number): string {
  switch (status) {
    case 400:
      return 'Dữ liệu yêu cầu không hợp lệ.';
    case 401:
      return 'Phiên đăng nhập đã hết hạn hoặc không hợp lệ.';
    case 403:
      return 'Bạn không có quyền thực hiện thao tác này.';
    case 404:
      return 'Không tìm thấy dữ liệu yêu cầu.';
    case 409:
      return 'Xung đột dữ liệu hoặc trạng thái không hợp lệ.';
    case 422:
      return 'Dữ liệu không thể xử lý.';
    case 429:
      return 'Thao tác quá nhanh. Vui lòng thử lại sau ít phút.';
    default:
      if (status && status >= 500) {
        return 'Lỗi hệ thống máy chủ. Vui lòng thử lại sau.';
      }
      return 'Không thể kết nối tới máy chủ. Vui lòng kiểm tra kết nối mạng.';
  }
}

function isFieldErrorArray(value: unknown): value is FieldErrorDetail[] {
  return (
    Array.isArray(value) &&
    value.every(
      (item) =>
        Boolean(item) &&
        typeof item === 'object' &&
        typeof (item as Record<string, unknown>).message === 'string'
    )
  );
}

export function toApiError(error: unknown): ApiError {
  if (error instanceof ApiError) {
    return error;
  }

  if (axios.isAxiosError(error)) {
    const axiosErr = error as AxiosError<Partial<ApiResponse<unknown>>>;
    const status = axiosErr.response?.status;
    const payload = axiosErr.response?.data;

    if (payload && typeof payload === 'object') {
      const code =
        typeof payload.code === 'string' && payload.code.trim().length > 0
          ? payload.code
          : status
            ? `HTTP_${status}`
            : 'NETWORK_ERROR';
      const message =
        typeof payload.message === 'string' && payload.message.trim().length > 0
          ? payload.message
          : defaultMessageForStatus(status);
      const errors = isFieldErrorArray(payload.errors) ? payload.errors : [];

      return new ApiError({
        status,
        code,
        message,
        errors,
        traceId: typeof payload.traceId === 'string' ? payload.traceId : null,
        data: payload.data,
      });
    }

    return new ApiError({
      status,
      code: status ? `HTTP_${status}` : 'NETWORK_ERROR',
      message: defaultMessageForStatus(status),
      errors: [],
    });
  }

  if (error instanceof Error) {
    return new ApiError({
      code: 'UNKNOWN_ERROR',
      message: error.message || 'Đã xảy ra lỗi không xác định.',
    });
  }

  return new ApiError({
    code: 'UNKNOWN_ERROR',
    message: 'Đã xảy ra lỗi không xác định.',
  });
}

async function performSingleFlightRefresh(): Promise<string> {
  if (refreshPromise) {
    return refreshPromise;
  }

  const refreshToken = useAuthStore.getState().refreshToken;
  if (!refreshToken) {
    useAuthStore.getState().clearSession();
    authNavigation.redirectToLogin();
    throw new ApiError({
      status: 401,
      code: 'UNAUTHORIZED',
      message: 'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.',
    });
  }

  const refreshUrl = `${API_BASE_URL}/api/v1/auth/refresh`;

  // Use raw axios (outside axiosClient interceptors) so refresh failures never recurse.
  refreshPromise = axios
    .post<ApiResponse<TokenResponse>>(
      refreshUrl,
      { refreshToken },
      {
        timeout: 15_000,
        headers: { 'Content-Type': 'application/json' },
      }
    )
    .then((response) => {
      const tokenPayload = response.data?.data;
      if (!tokenPayload?.accessToken || !tokenPayload?.refreshToken || !tokenPayload?.user) {
        throw new ApiError({
          status: 401,
          code: 'UNAUTHORIZED',
          message: 'Phản hồi làm mới phiên đăng nhập không hợp lệ.',
        });
      }
      useAuthStore.getState().setSession(tokenPayload);
      return tokenPayload.accessToken;
    })
    .catch((err: unknown) => {
      useAuthStore.getState().clearSession();
      authNavigation.redirectToLogin();
      throw toApiError(err);
    })
    .finally(() => {
      refreshPromise = null;
    });

  return refreshPromise;
}

axiosClient.interceptors.request.use(
  (config: InternalAxiosRequestConfig) => {
    const token = useAuthStore.getState().accessToken;
    if (token && !isAuthBypassUrl(config.url)) {
      config.headers.set('Authorization', `Bearer ${token}`);
    }
    if (config.data instanceof FormData) {
      config.headers.delete('Content-Type');
    }
    return config;
  },
  (error: unknown) => Promise.reject(toApiError(error))
);

axiosClient.interceptors.response.use(
  (response) => response,
  async (error: unknown) => {
    if (!axios.isAxiosError(error)) {
      return Promise.reject(toApiError(error));
    }

    const originalRequest = error.config as RetryableRequestConfig | undefined;
    const status = error.response?.status;

    if (
      status === 401 &&
      originalRequest &&
      !originalRequest._retry &&
      !isAuthBypassUrl(originalRequest.url)
    ) {
      originalRequest._retry = true;
      try {
        const newAccessToken = await performSingleFlightRefresh();
        originalRequest.headers.set('Authorization', `Bearer ${newAccessToken}`);
        return await axiosClient.request(originalRequest);
      } catch (refreshError: unknown) {
        return Promise.reject(toApiError(refreshError));
      }
    }

    return Promise.reject(toApiError(error));
  }
);

export function unwrapResponse<T>(response: AxiosResponse<ApiResponse<T>>): T {
  return response.data.data;
}
