export type Role = 'ADMIN' | 'STAFF';

export interface FieldErrorDetail {
  field: string | null;
  code: string;
  message: string;
  meta?: Record<string, unknown> | null;
}

export interface ApiResponse<T> {
  success: boolean;
  code: string;
  message: string;
  data: T;
  errors?: FieldErrorDetail[];
  timestamp: string;
  traceId?: string | null;
}

export interface PageResponse<T> {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  hasNext: boolean;
}

export interface UserDto {
  id: number;
  username: string;
  fullName: string;
  email: string | null;
  role: Role;
  isActive: boolean;
  lastLoginAt: string | null;
  createdAt: string;
}

export interface TokenResponse {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  expiresInSeconds: number;
  user: UserDto;
}

export interface ApiErrorOptions {
  status?: number;
  code: string;
  message: string;
  errors?: FieldErrorDetail[];
  traceId?: string | null;
  data?: unknown;
}

export class ApiError extends Error {
  readonly status?: number;
  readonly code: string;
  readonly errors: FieldErrorDetail[];
  readonly traceId?: string | null;
  readonly data?: unknown;

  constructor(options: ApiErrorOptions) {
    super(options.message);
    this.name = 'ApiError';
    this.status = options.status;
    this.code = options.code;
    this.errors = options.errors ?? [];
    this.traceId = options.traceId ?? null;
    this.data = options.data;
    Object.setPrototypeOf(this, ApiError.prototype);
  }
}

export function isApiError(error: unknown): error is ApiError {
  return error instanceof ApiError;
}
