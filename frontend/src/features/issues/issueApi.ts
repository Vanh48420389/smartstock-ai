import type { QueryClient } from '@tanstack/react-query';
import type { CancelDocumentPayload } from '@/features/receipts/receiptApi';
import { axiosClient, unwrapResponse } from '@/shared/api/axiosClient';
import type { DocumentStatus, IssueType } from '@/shared/components/DocumentStatusTag';
import type { ApiResponse, PageResponse } from '@/shared/types/api';

export interface IssueItemResponse {
  id: number;
  productId: number;
  sku: string;
  productName: string;
  unit: string;
  quantity: number;
  unitPrice: number;
  lineTotal: number;
  note: string | null;
}

export interface IssueResponse {
  id: number;
  issueCode: string;
  issueType: IssueType;
  customerName: string | null;
  customerPhone: string | null;
  issueDate: string;
  status: DocumentStatus;
  totalAmount: number;
  note: string | null;
  createdBy: string | null;
  confirmedBy: string | null;
  confirmedAt: string | null;
  cancelledBy: string | null;
  cancelledAt: string | null;
  cancelReason: string | null;
  createdAt: string;
  updatedAt: string;
  items: IssueItemResponse[];
}

export interface IssueItemPayload {
  productId: number;
  quantity: number;
  unitPrice?: number | null;
  note?: string | null;
}

export interface IssueCreatePayload {
  issueType?: IssueType | null;
  customerName?: string | null;
  customerPhone?: string | null;
  issueDate?: string | null;
  note?: string | null;
  items: IssueItemPayload[];
}

export interface ListIssuesParams {
  keyword?: string;
  issueType?: IssueType;
  status?: DocumentStatus;
  fromDate?: string;
  toDate?: string;
  page?: number;
  size?: number;
  sort?: string;
}

export function invalidateIssueRelatedQueries(queryClient: QueryClient, issueId?: number): void {
  void queryClient.invalidateQueries({ queryKey: ['stock-issues'] });
  if (issueId !== undefined) {
    void queryClient.invalidateQueries({ queryKey: ['stock-issue', issueId] });
  }
  void queryClient.invalidateQueries({ queryKey: ['products'] });
  void queryClient.invalidateQueries({ queryKey: ['stock-movements'] });
  void queryClient.invalidateQueries({ queryKey: ['dashboard'] });
}

export const issueApi = {
  async listIssues(params: ListIssuesParams = {}): Promise<PageResponse<IssueResponse>> {
    const response = await axiosClient.get<ApiResponse<PageResponse<IssueResponse>>>(
      '/api/v1/stock-issues',
      {
        params: {
          keyword: params.keyword?.trim() || undefined,
          issueType: params.issueType ?? undefined,
          status: params.status ?? undefined,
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

  async getIssue(id: number): Promise<IssueResponse> {
    const response = await axiosClient.get<ApiResponse<IssueResponse>>(
      `/api/v1/stock-issues/${id}`
    );
    return unwrapResponse(response);
  },

  async createIssue(payload: IssueCreatePayload): Promise<IssueResponse> {
    const response = await axiosClient.post<ApiResponse<IssueResponse>>(
      '/api/v1/stock-issues',
      payload
    );
    return unwrapResponse(response);
  },

  async cancelIssue(
    id: number,
    payload: CancelDocumentPayload = {}
  ): Promise<IssueResponse> {
    const response = await axiosClient.post<ApiResponse<IssueResponse>>(
      `/api/v1/stock-issues/${id}/cancel`,
      payload
    );
    return unwrapResponse(response);
  },
};
