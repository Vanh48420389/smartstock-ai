import type { QueryClient } from '@tanstack/react-query';
import type { ReceiptResponse } from '@/features/receipts/receiptApi';
import { axiosClient, unwrapResponse } from '@/shared/api/axiosClient';
import type { ApiResponse, PageResponse } from '@/shared/types/api';

export type AiScanStatus = 'PROCESSING' | 'EXTRACTED' | 'CONFIRMED' | 'REJECTED' | 'FAILED';

export type MatchStatus = 'EXACT_MATCH' | 'SUGGESTED_MATCH' | 'UNMATCHED';

export interface ExtractedMeta {
  invoiceNumber: string | null;
  invoiceDate: string | null;
  currency: string;
  extractedGrandTotal: number | null;
  computedGrandTotal: number;
  warnings: string[];
}

export interface MatchedSupplier {
  id: number;
  code: string;
  name: string;
}

export interface SupplierCandidate {
  id: number;
  code: string;
  name: string;
  score: number;
}

export interface SupplierMatch {
  rawName: string | null;
  rawPhone: string | null;
  rawTaxCode: string | null;
  rawAddress: string | null;
  matchStatus: MatchStatus;
  matchScore: number | null;
  matchedSupplier: MatchedSupplier | null;
  candidates: SupplierCandidate[];
}

export interface MatchedProduct {
  id: number;
  sku: string;
  name: string;
  unit: string;
  currentStock: number;
  currentImportPrice: number;
}

export interface ProductCandidate {
  id: number;
  sku: string;
  name: string;
  unit: string;
  score: number;
}

export interface MatchedItem {
  lineIndex: number;
  rawSku: string | null;
  rawName: string | null;
  rawUnit: string | null;
  quantity: number;
  unitPrice: number;
  extractedLineTotal: number | null;
  computedLineTotal: number;
  confidence: number | null;
  warnings: string[];
  note: string | null;
  matchStatus: MatchStatus;
  matchedProduct: MatchedProduct | null;
  candidates: ProductCandidate[];
}

export interface ReceiptScanPreviewResponse {
  scanLogId: number;
  status: AiScanStatus;
  imageUrl: string;
  providerName: string | null;
  modelName: string | null;
  latencyMs: number | null;
  overallConfidence: number | null;
  extractedMeta: ExtractedMeta;
  supplierMatch: SupplierMatch;
  items: MatchedItem[];
}

export interface AiReceiptConfirmItemPayload {
  productId: number;
  quantity: number;
  unitPrice: number;
  rawExtractedName?: string | null;
  note?: string | null;
}

export interface AiReceiptConfirmPayload {
  supplierId: number;
  invoiceNumber?: string | null;
  receiptDate?: string | null;
  saveAsDraft?: boolean;
  updateProductImportPrice?: boolean;
  note?: string | null;
  items: AiReceiptConfirmItemPayload[];
}

export interface AiScanLogSummaryResponse {
  scanLogId: number;
  originalFileName: string;
  imageUrl: string;
  providerName: string | null;
  modelName: string | null;
  status: AiScanStatus;
  overallConfidence: number | null;
  promptTokens: number | null;
  completionTokens: number | null;
  latencyMs: number | null;
  errorMessage: string | null;
  linkedReceiptId: number | null;
  createdById: number | null;
  createdBy: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface ListScanLogsParams {
  status?: AiScanStatus;
  page?: number;
  size?: number;
  sort?: string;
}

export function invalidateAiScanRelatedQueries(
  queryClient: QueryClient,
  options: { confirmed?: boolean } = {}
): void {
  void queryClient.invalidateQueries({ queryKey: ['ai-scan-logs'] });
  if (options.confirmed) {
    void queryClient.invalidateQueries({ queryKey: ['stock-receipts'] });
    void queryClient.invalidateQueries({ queryKey: ['products'] });
    void queryClient.invalidateQueries({ queryKey: ['stock-movements'] });
    void queryClient.invalidateQueries({ queryKey: ['dashboard'] });
  }
}

export const aiScanApi = {
  async scanInvoice(file: File, note?: string): Promise<ReceiptScanPreviewResponse> {
    const formData = new FormData();
    formData.append('file', file);
    const trimmedNote = note?.trim();
    if (trimmedNote) {
      formData.append('note', trimmedNote);
    }
    const response = await axiosClient.post<ApiResponse<ReceiptScanPreviewResponse>>(
      '/api/v1/ai/receipts/scan',
      formData,
      { timeout: 60_000 }
    );
    return unwrapResponse(response);
  },

  async listScanLogs(
    params: ListScanLogsParams = {}
  ): Promise<PageResponse<AiScanLogSummaryResponse>> {
    const response = await axiosClient.get<ApiResponse<PageResponse<AiScanLogSummaryResponse>>>(
      '/api/v1/ai/receipts/logs',
      {
        params: {
          status: params.status ?? undefined,
          page: params.page ?? 0,
          size: params.size ?? 20,
          sort: params.sort ?? 'createdAt,desc',
        },
      }
    );
    return unwrapResponse(response);
  },

  async getScanPreview(scanLogId: number): Promise<ReceiptScanPreviewResponse> {
    const response = await axiosClient.get<ApiResponse<ReceiptScanPreviewResponse>>(
      `/api/v1/ai/receipts/${scanLogId}`
    );
    return unwrapResponse(response);
  },

  async fetchScanImageBlob(imageUrl: string, signal?: AbortSignal): Promise<Blob> {
    const response = await axiosClient.get<Blob>(imageUrl, {
      responseType: 'blob',
      signal,
    });
    return response.data;
  },

  async confirmScan(
    scanLogId: number,
    payload: AiReceiptConfirmPayload
  ): Promise<ReceiptResponse> {
    const response = await axiosClient.post<ApiResponse<ReceiptResponse>>(
      `/api/v1/ai/receipts/${scanLogId}/confirm`,
      payload
    );
    return unwrapResponse(response);
  },

  async rejectScan(scanLogId: number, reason?: string): Promise<AiScanLogSummaryResponse> {
    const trimmedReason = reason?.trim();
    const response = await axiosClient.post<ApiResponse<AiScanLogSummaryResponse>>(
      `/api/v1/ai/receipts/${scanLogId}/reject`,
      trimmedReason ? { reason: trimmedReason } : {}
    );
    return unwrapResponse(response);
  },
};
