import type { QueryClient } from '@tanstack/react-query';
import { axiosClient, unwrapResponse } from '@/shared/api/axiosClient';
import type { DocumentStatus, ReceiptSource } from '@/shared/components/DocumentStatusTag';
import type { ApiResponse, PageResponse } from '@/shared/types/api';

export interface ReceiptItemResponse {
  id: number;
  productId: number;
  sku: string;
  productName: string;
  unit: string;
  quantity: number;
  unitPrice: number;
  lineTotal: number;
  rawExtractedName: string | null;
  note: string | null;
}

export interface ReceiptResponse {
  id: number;
  receiptCode: string;
  supplierId: number;
  supplierCode: string;
  supplierName: string;
  invoiceNumber: string | null;
  receiptDate: string;
  status: DocumentStatus;
  source: ReceiptSource;
  aiScanLogId: number | null;
  totalAmount: number;
  note: string | null;
  createdById: number;
  createdBy: string | null;
  confirmedBy: string | null;
  confirmedAt: string | null;
  cancelledBy: string | null;
  cancelledAt: string | null;
  cancelReason: string | null;
  createdAt: string;
  updatedAt: string;
  items: ReceiptItemResponse[];
}

export interface ReceiptItemPayload {
  productId: number;
  quantity: number;
  unitPrice: number;
  rawExtractedName?: string | null;
  note?: string | null;
}

export interface ReceiptCreatePayload {
  supplierId: number;
  invoiceNumber?: string | null;
  receiptDate?: string | null;
  confirmImmediately?: boolean;
  updateProductImportPrice?: boolean;
  note?: string | null;
  items: ReceiptItemPayload[];
}

export interface ReceiptPrefillItem {
  productId: number;
  sku: string;
  productName: string;
  unit: string;
  quantity: number;
  unitPrice?: number | null;
  currentStock?: number;
  note?: string;
}

export interface ReceiptCreateLocationState {
  prefillItems?: ReceiptPrefillItem[];
  note?: string;
  sourceLabel?: string;
}

export interface ReceiptConfirmPayload {
  updateProductImportPrice?: boolean;
}

export interface CancelDocumentPayload {
  cancelReason?: string | null;
}

export interface ListReceiptsParams {
  keyword?: string;
  supplierId?: number;
  status?: DocumentStatus;
  source?: ReceiptSource;
  fromDate?: string;
  toDate?: string;
  page?: number;
  size?: number;
  sort?: string;
}

/**
 * Checks whether the current user can see the Cancel button for a stock receipt.
 * Uses createdById to match the backend's creator userId ownership rule on DRAFT receipts.
 */
export function canCancelReceipt(
  receipt: Pick<ReceiptResponse, 'status' | 'createdById'>,
  isAdmin: boolean,
  currentUserId?: number | null
): boolean {
  if (receipt.status === 'CANCELLED') {
    return false;
  }
  if (receipt.status === 'CONFIRMED') {
    return isAdmin;
  }
  return (
    isAdmin ||
    (typeof currentUserId === 'number' &&
      typeof receipt.createdById === 'number' &&
      receipt.createdById === currentUserId)
  );
}

export function invalidateReceiptRelatedQueries(queryClient: QueryClient, receiptId?: number): void {
  void queryClient.invalidateQueries({ queryKey: ['stock-receipts'] });
  if (receiptId !== undefined) {
    void queryClient.invalidateQueries({ queryKey: ['stock-receipt', receiptId] });
  }
  void queryClient.invalidateQueries({ queryKey: ['products'] });
  void queryClient.invalidateQueries({ queryKey: ['stock-movements'] });
  void queryClient.invalidateQueries({ queryKey: ['dashboard'] });
}

export const receiptApi = {
  async listReceipts(params: ListReceiptsParams = {}): Promise<PageResponse<ReceiptResponse>> {
    const response = await axiosClient.get<ApiResponse<PageResponse<ReceiptResponse>>>(
      '/api/v1/stock-receipts',
      {
        params: {
          keyword: params.keyword?.trim() || undefined,
          supplierId: params.supplierId ?? undefined,
          status: params.status ?? undefined,
          source: params.source ?? undefined,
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

  async getReceipt(id: number): Promise<ReceiptResponse> {
    const response = await axiosClient.get<ApiResponse<ReceiptResponse>>(
      `/api/v1/stock-receipts/${id}`
    );
    return unwrapResponse(response);
  },

  async createReceipt(payload: ReceiptCreatePayload): Promise<ReceiptResponse> {
    const response = await axiosClient.post<ApiResponse<ReceiptResponse>>(
      '/api/v1/stock-receipts',
      payload
    );
    return unwrapResponse(response);
  },

  async confirmReceipt(
    id: number,
    payload: ReceiptConfirmPayload = {}
  ): Promise<ReceiptResponse> {
    const response = await axiosClient.post<ApiResponse<ReceiptResponse>>(
      `/api/v1/stock-receipts/${id}/confirm`,
      payload
    );
    return unwrapResponse(response);
  },

  async cancelReceipt(
    id: number,
    payload: CancelDocumentPayload = {}
  ): Promise<ReceiptResponse> {
    const response = await axiosClient.post<ApiResponse<ReceiptResponse>>(
      `/api/v1/stock-receipts/${id}/cancel`,
      payload
    );
    return unwrapResponse(response);
  },
};
