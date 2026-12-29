import { axiosClient, unwrapResponse } from '@/shared/api/axiosClient';
import type { PageResponse, Role, TokenResponse, UserDto, ApiResponse } from '@/shared/types/api';

export interface LoginPayload {
  username: string;
  password: string;
}

export interface ListUsersParams {
  page?: number;
  size?: number;
  sort?: string;
}

export interface CreateUserPayload {
  username: string;
  password: string;
  fullName: string;
  email?: string | null;
  role: Role;
}

export const authApi = {
  async login(payload: LoginPayload): Promise<TokenResponse> {
    const response = await axiosClient.post<ApiResponse<TokenResponse>>('/api/v1/auth/login', payload);
    return unwrapResponse(response);
  },

  async refresh(refreshToken: string): Promise<TokenResponse> {
    const response = await axiosClient.post<ApiResponse<TokenResponse>>('/api/v1/auth/refresh', {
      refreshToken,
    });
    return unwrapResponse(response);
  },

  async getMe(): Promise<UserDto> {
    const response = await axiosClient.get<ApiResponse<UserDto>>('/api/v1/auth/me');
    return unwrapResponse(response);
  },

  async listUsers(params: ListUsersParams = {}): Promise<PageResponse<UserDto>> {
    const response = await axiosClient.get<ApiResponse<PageResponse<UserDto>>>('/api/v1/users', {
      params: {
        page: params.page ?? 0,
        size: params.size ?? 20,
        sort: params.sort ?? 'createdAt,desc',
      },
    });
    return unwrapResponse(response);
  },

  async createUser(payload: CreateUserPayload): Promise<UserDto> {
    const response = await axiosClient.post<ApiResponse<UserDto>>('/api/v1/users', payload);
    return unwrapResponse(response);
  },

  async updateUserStatus(id: number, isActive: boolean): Promise<UserDto> {
    const response = await axiosClient.patch<ApiResponse<UserDto>>(`/api/v1/users/${id}/status`, {
      isActive,
    });
    return unwrapResponse(response);
  },
};
