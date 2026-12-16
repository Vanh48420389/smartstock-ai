import { axiosClient, unwrapResponse } from '@/shared/api/axiosClient';
import type { ApiResponse, PageResponse } from '@/shared/types/api';

export interface SupplierResponse {
  id: number;
  code: string;
  name: string;
  phone: string | null;
  email: string | null;
  address: string | null;
  taxCode: string | null;
  note: string | null;
  isActive: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface SupplierRequestPayload {
  code: string;
  name: string;
  phone?: string | null;
  email?: string | null;
  address?: string | null;
  taxCode?: string | null;
  note?: string | null;
}

export interface ListSuppliersParams {
  keyword?: string;
  includeInactive?: boolean;
  page?: number;
  size?: number;
  sort?: string;
}

export const supplierApi = {
  async listSuppliers(params: ListSuppliersParams = {}): Promise<PageResponse<SupplierResponse>> {
    const response = await axiosClient.get<ApiResponse<PageResponse<SupplierResponse>>>(
      '/api/v1/suppliers',
      {
        params: {
          keyword: params.keyword?.trim() || undefined,
          includeInactive: params.includeInactive ?? false,
          page: params.page ?? 0,
          size: params.size ?? 20,
          sort: params.sort ?? 'createdAt,desc',
        },
      }
    );
    return unwrapResponse(response);
  },

  async createSupplier(payload: SupplierRequestPayload): Promise<SupplierResponse> {
    const response = await axiosClient.post<ApiResponse<SupplierResponse>>(
      '/api/v1/suppliers',
      payload
    );
    return unwrapResponse(response);
  },

  async updateSupplier(id: number, payload: SupplierRequestPayload): Promise<SupplierResponse> {
    const response = await axiosClient.put<ApiResponse<SupplierResponse>>(
      `/api/v1/suppliers/${id}`,
      payload
    );
    return unwrapResponse(response);
  },

  async deleteSupplier(id: number): Promise<void> {
    await axiosClient.delete<ApiResponse<null>>(`/api/v1/suppliers/${id}`);
  },
};
