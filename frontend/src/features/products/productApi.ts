import { axiosClient, unwrapResponse } from '@/shared/api/axiosClient';
import type { ApiResponse, PageResponse } from '@/shared/types/api';

export interface ProductResponse {
  id: number;
  sku: string;
  barcode: string | null;
  name: string;
  category: string | null;
  unit: string;
  importPrice: number;
  sellPrice: number;
  currentStock: number;
  minStockThreshold: number;
  description: string | null;
  isLowStock: boolean;
  isActive: boolean;
  version: number;
  createdAt: string;
  updatedAt: string;
}

export interface ProductCreatePayload {
  sku: string;
  barcode?: string | null;
  name: string;
  category?: string | null;
  unit: string;
  importPrice?: number | null;
  sellPrice?: number | null;
  minStockThreshold?: number | null;
  description?: string | null;
}

export interface ProductUpdatePayload {
  sku?: string;
  barcode?: string | null;
  name: string;
  category?: string | null;
  unit: string;
  importPrice?: number;
  sellPrice?: number;
  minStockThreshold?: number;
  description?: string | null;
  version?: number;
}

export interface ListProductsParams {
  keyword?: string;
  category?: string;
  lowStockOnly?: boolean;
  includeInactive?: boolean;
  page?: number;
  size?: number;
  sort?: string;
}

export const productApi = {
  async listProducts(params: ListProductsParams = {}): Promise<PageResponse<ProductResponse>> {
    const response = await axiosClient.get<ApiResponse<PageResponse<ProductResponse>>>(
      '/api/v1/products',
      {
        params: {
          keyword: params.keyword?.trim() || undefined,
          category: params.category?.trim() || undefined,
          lowStockOnly: params.lowStockOnly ?? false,
          includeInactive: params.includeInactive ?? false,
          page: params.page ?? 0,
          size: params.size ?? 20,
          sort: params.sort ?? 'createdAt,desc',
        },
      }
    );
    return unwrapResponse(response);
  },

  async getProduct(id: number): Promise<ProductResponse> {
    const response = await axiosClient.get<ApiResponse<ProductResponse>>(`/api/v1/products/${id}`);
    return unwrapResponse(response);
  },

  async createProduct(payload: ProductCreatePayload): Promise<ProductResponse> {
    const response = await axiosClient.post<ApiResponse<ProductResponse>>(
      '/api/v1/products',
      payload
    );
    return unwrapResponse(response);
  },

  async updateProduct(id: number, payload: ProductUpdatePayload): Promise<ProductResponse> {
    const response = await axiosClient.put<ApiResponse<ProductResponse>>(
      `/api/v1/products/${id}`,
      payload
    );
    return unwrapResponse(response);
  },

  async deleteProduct(id: number): Promise<void> {
    await axiosClient.delete<ApiResponse<null>>(`/api/v1/products/${id}`);
  },
};
