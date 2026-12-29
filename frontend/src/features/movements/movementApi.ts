import { axiosClient, unwrapResponse } from '@/shared/api/axiosClient';
import type { MovementType, ReferenceType } from '@/shared/components/DocumentStatusTag';
import type { ApiResponse, PageResponse } from '@/shared/types/api';

export interface StockMovementResponse {
  id: number;
  productId: number;
  sku: string;
  productName: string;
  movementType: MovementType;
  quantityChange: number;
  stockBefore: number;
  stockAfter: number;
  unitPrice: number;
  referenceType: ReferenceType;
  referenceId: number | null;
  referenceCode: string | null;
  note: string | null;
  createdBy: string | null;
  createdAt: string;
}

export interface ListStockMovementsParams {
  productId?: number;
  movementType?: MovementType;
  fromDate?: string;
  toDate?: string;
  page?: number;
  size?: number;
  sort?: string;
}

export interface StockAdjustmentRequest {
  productId: number;
  actualStock: number;
  note: string;
}

export const movementApi = {
  async listMovements(
    params: ListStockMovementsParams = {}
  ): Promise<PageResponse<StockMovementResponse>> {
    const response = await axiosClient.get<ApiResponse<PageResponse<StockMovementResponse>>>(
      '/api/v1/stock-movements',
      {
        params: {
          productId: params.productId ?? undefined,
          movementType: params.movementType ?? undefined,
          fromDate: params.fromDate ?? undefined,
          toDate: params.toDate ?? undefined,
          page: params.page ?? 0,
          size: params.size ?? 20,
          sort: params.sort ?? 'createdAt,desc',
        },
      }
    );
    return unwrapResponse(response);
  },

  async adjustStock(payload: StockAdjustmentRequest): Promise<StockMovementResponse> {
    const response = await axiosClient.post<ApiResponse<StockMovementResponse>>(
      '/api/v1/stock-movements/adjust',
      payload
    );
    return unwrapResponse(response);
  },
};
