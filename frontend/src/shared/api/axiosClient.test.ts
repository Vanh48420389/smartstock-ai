import axios, { type AxiosAdapter, AxiosHeaders, type AxiosResponse } from 'axios';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AUTH_STORAGE_KEY, useAuthStore } from '@/app/authStore';
import { authNavigation, axiosClient } from '@/shared/api/axiosClient';
import { ApiError, type ApiResponse, type TokenResponse, type UserDto } from '@/shared/types/api';

const SAMPLE_ADMIN: UserDto = {
  id: 1,
  username: 'admin',
  fullName: 'Quản trị viên Kho',
  email: 'admin@smartstock.vn',
  role: 'ADMIN',
  isActive: true,
  lastLoginAt: '2026-12-15T08:00:00Z',
  createdAt: '2026-12-01T08:00:00Z',
};

function makeResponse<T>(
  config: Parameters<AxiosAdapter>[0],
  status: number,
  data: T
): AxiosResponse<T> {
  return {
    data,
    status,
    statusText: String(status),
    headers: {},
    config,
  };
}

function makeAxiosError(
  config: Parameters<AxiosAdapter>[0],
  status: number,
  data: Partial<ApiResponse<unknown>>
) {
  return new axios.AxiosError(
    data.message ?? `Request failed with status ${status}`,
    axios.AxiosError.ERR_BAD_REQUEST,
    config,
    undefined,
    makeResponse(config, status, data)
  );
}

describe('axiosClient interceptors', () => {
  const originalAdapter = axiosClient.defaults.adapter;

  beforeEach(() => {
    window.localStorage.clear();
    useAuthStore.getState().clearSession();
  });

  afterEach(() => {
    axiosClient.defaults.adapter = originalAdapter;
    vi.restoreAllMocks();
  });

  it('attaches Bearer token for protected endpoints and skips auth endpoints', async () => {
    useAuthStore.getState().setSession({
      accessToken: 'token-123',
      refreshToken: 'refresh-123',
      user: SAMPLE_ADMIN,
    });

    const capturedAuthHeaders: Array<{ url?: string; auth?: string }> = [];
    axiosClient.defaults.adapter = async (config) => {
      const headers = AxiosHeaders.from(config.headers);
      capturedAuthHeaders.push({
        url: config.url,
        auth: headers.getAuthorization()?.toString(),
      });
      return makeResponse(config, 200, {
        success: true,
        code: 'SUCCESS',
        message: 'OK',
        data: null,
        timestamp: '2026-12-15T08:00:00Z',
      });
    };

    await axiosClient.get('/api/v1/products');
    await axiosClient.post('/api/v1/auth/login', { username: 'admin', password: 'secret' });
    await axiosClient.post('/api/v1/auth/refresh', { refreshToken: 'refresh-123' });

    expect(capturedAuthHeaders).toEqual([
      { url: '/api/v1/products', auth: 'Bearer token-123' },
      { url: '/api/v1/auth/login', auth: undefined },
      { url: '/api/v1/auth/refresh', auth: undefined },
    ]);
  });

  it('does not trigger refresh on 401 from /auth/login or /auth/refresh', async () => {
    useAuthStore.getState().setSession({
      accessToken: 'old-access',
      refreshToken: 'old-refresh',
      user: SAMPLE_ADMIN,
    });

    const postSpy = vi.spyOn(axios, 'post');
    axiosClient.defaults.adapter = async (config) => {
      throw makeAxiosError(config, 401, {
        success: false,
        code: 'UNAUTHORIZED',
        message: 'Tên đăng nhập hoặc mật khẩu không chính xác',
      });
    };

    await expect(
      axiosClient.post('/api/v1/auth/login', { username: 'admin', password: 'wrong' })
    ).rejects.toMatchObject({
      name: 'ApiError',
      status: 401,
      code: 'UNAUTHORIZED',
      message: 'Tên đăng nhập hoặc mật khẩu không chính xác',
    });

    await expect(
      axiosClient.post('/api/v1/auth/refresh', { refreshToken: 'old-refresh' })
    ).rejects.toBeInstanceOf(ApiError);

    expect(postSpy).not.toHaveBeenCalled();
  });

  it('performs single-flight refresh on concurrent 401s and replays both requests', async () => {
    useAuthStore.getState().setSession({
      accessToken: 'expired-access',
      refreshToken: 'valid-refresh',
      user: SAMPLE_ADMIN,
    });

    const refreshedTokens: TokenResponse = {
      accessToken: 'fresh-access',
      refreshToken: 'fresh-refresh',
      tokenType: 'Bearer',
      expiresInSeconds: 3600,
      user: SAMPLE_ADMIN,
    };

    const refreshPostSpy = vi.spyOn(axios, 'post').mockResolvedValue({
      data: {
        success: true,
        code: 'SUCCESS',
        message: 'OK',
        data: refreshedTokens,
        timestamp: '2026-12-15T08:05:00Z',
      },
      status: 200,
      statusText: '200',
      headers: {},
      config: { headers: new AxiosHeaders() },
    });

    axiosClient.defaults.adapter = async (config) => {
      const authHeader = AxiosHeaders.from(config.headers).getAuthorization()?.toString();
      if (authHeader === 'Bearer expired-access') {
        throw makeAxiosError(config, 401, {
          success: false,
          code: 'UNAUTHORIZED',
          message: 'JWT expired',
        });
      }
      return makeResponse(config, 200, {
        success: true,
        code: 'SUCCESS',
        message: 'OK',
        data: { endpoint: config.url, authHeader },
        timestamp: '2026-12-15T08:05:01Z',
      });
    };

    const [res1, res2] = await Promise.all([
      axiosClient.get('/api/v1/products'),
      axiosClient.get('/api/v1/users'),
    ]);

    expect(refreshPostSpy).toHaveBeenCalledTimes(1);
    expect(refreshPostSpy).toHaveBeenCalledWith(
      '/api/v1/auth/refresh',
      { refreshToken: 'valid-refresh' },
      expect.objectContaining({ headers: { 'Content-Type': 'application/json' } })
    );
    expect(res1.data.data).toEqual({
      endpoint: '/api/v1/products',
      authHeader: 'Bearer fresh-access',
    });
    expect(res2.data.data).toEqual({
      endpoint: '/api/v1/users',
      authHeader: 'Bearer fresh-access',
    });
    expect(useAuthStore.getState().accessToken).toBe('fresh-access');
    expect(useAuthStore.getState().refreshToken).toBe('fresh-refresh');
  });

  it('clears session and redirects to /login when refresh fails', async () => {
    useAuthStore.getState().setSession({
      accessToken: 'expired-access',
      refreshToken: 'invalid-refresh',
      user: SAMPLE_ADMIN,
    });

    const redirectSpy = vi.spyOn(authNavigation, 'redirectToLogin').mockImplementation(() => {});
    vi.spyOn(axios, 'post').mockRejectedValue(
      makeAxiosError({ headers: new AxiosHeaders() }, 401, {
        success: false,
        code: 'UNAUTHORIZED',
        message: 'Refresh token đã hết hạn',
      })
    );

    axiosClient.defaults.adapter = async (config) => {
      throw makeAxiosError(config, 401, {
        success: false,
        code: 'UNAUTHORIZED',
        message: 'JWT expired',
      });
    };

    await expect(axiosClient.get('/api/v1/auth/me')).rejects.toMatchObject({
      name: 'ApiError',
      status: 401,
      code: 'UNAUTHORIZED',
      message: 'Refresh token đã hết hạn',
    });

    expect(useAuthStore.getState().isAuthenticated).toBe(false);
    expect(useAuthStore.getState().accessToken).toBeNull();
    expect(window.localStorage.getItem(AUTH_STORAGE_KEY)).toBeNull();
    expect(redirectSpy).toHaveBeenCalledTimes(1);
  });

  it('extracts structured backend ApiError payloads on 409 conflict', async () => {
    useAuthStore.getState().setSession({
      accessToken: 'valid-access',
      refreshToken: 'valid-refresh',
      user: SAMPLE_ADMIN,
    });

    axiosClient.defaults.adapter = async (config) => {
      throw makeAxiosError(config, 409, {
        success: false,
        code: 'INSUFFICIENT_STOCK',
        message: 'Không đủ tồn kho để xuất hàng cho 1 sản phẩm',
        traceId: 'trace-xyz',
        errors: [
          {
            field: 'items[0].quantity',
            code: 'STOCK_NOT_ENOUGH',
            message: 'Sản phẩm AQUA-500ML chỉ còn 6 chai, yêu cầu xuất 10 chai',
          },
        ],
      });
    };

    await expect(axiosClient.post('/api/v1/stock-issues', {})).rejects.toMatchObject({
      name: 'ApiError',
      status: 409,
      code: 'INSUFFICIENT_STOCK',
      traceId: 'trace-xyz',
      errors: [
        {
          field: 'items[0].quantity',
          code: 'STOCK_NOT_ENOUGH',
          message: 'Sản phẩm AQUA-500ML chỉ còn 6 chai, yêu cầu xuất 10 chai',
        },
      ],
    });
  });

  it('preserves FormData payloads without forcing application/json Content-Type', async () => {
    useAuthStore.getState().setSession({
      accessToken: 'valid-access',
      refreshToken: 'valid-refresh',
      user: SAMPLE_ADMIN,
    });

    const captured: Array<{
      url?: string;
      isFormData: boolean;
      contentType?: string;
    }> = [];

    axiosClient.defaults.adapter = async (config) => {
      const headers = AxiosHeaders.from(config.headers);
      captured.push({
        url: config.url,
        isFormData: config.data instanceof FormData,
        contentType: headers.getContentType()?.toString(),
      });
      return makeResponse(config, 200, {
        success: true,
        code: 'SUCCESS',
        message: 'OK',
        data: null,
        timestamp: '2026-12-16T05:00:00Z',
      });
    };

    const formData = new FormData();
    formData.append('file', new Blob(['fake-image'], { type: 'image/png' }), 'invoice.png');
    formData.append('note', 'Hóa đơn sáng');

    await axiosClient.post('/api/v1/ai/receipts/scan', formData);
    await axiosClient.post('/api/v1/ai/receipts/scan', formData, {
      headers: { 'Content-Type': 'application/json' },
    });
    await axiosClient.post('/api/v1/products', { sku: 'AQUA-500ML' });

    expect(captured[0].isFormData).toBe(true);
    expect(captured[0].contentType ?? '').not.toContain('application/json');
    expect(captured[1].isFormData).toBe(true);
    expect(captured[1].contentType ?? '').not.toContain('application/json');
    expect(captured[2].isFormData).toBe(false);
    expect(captured[2].contentType).toContain('application/json');
  });
});
