import { axiosClient, unwrapResponse } from '@/shared/api/axiosClient';
import type { ApiResponse } from '@/shared/types/api';

export type UrgencyLevel = 'CRITICAL' | 'HIGH' | 'MEDIUM';

export type AlertReasonCode =
  | 'OUT_OF_STOCK'
  | 'SALES_SPIKE'
  | 'PROJECTED_STOCKOUT'
  | 'BELOW_THRESHOLD_STEADY'
  | 'SLOW_MOVING_LOW_STOCK';

export type AlertStatus = 'OPEN' | 'ACKNOWLEDGED' | 'ORDERED' | 'DISMISSED';

export interface SummaryCounts {
  critical: number;
  high: number;
  medium: number;
}

export interface AlertMetrics {
  soldLast7d: number;
  soldLast30d: number;
  avgDaily7d: number | null;
  avgDailyPrev23d: number | null;
  avgDaily30d: number | null;
  velocityChangePct: number | null;
  estimatedDaysLeft: number | null;
}

export interface AlertItemResponse {
  alertId: number;
  productId: number;
  sku: string;
  productName: string;
  unit: string;
  currentStock: number;
  minStockThreshold: number;
  metrics: AlertMetrics;
  urgencyLevel: UrgencyLevel;
  reasonCode: AlertReasonCode;
  aiExplanation: string;
  suggestedReorderQty: number;
  actionAdvice: string;
  alertStatus: AlertStatus;
}

export interface StockAlertAnalysisResponse {
  analysisBatchId: string | null;
  analyzedAt: string | null;
  targetCoverDays: number;
  fromCache: boolean;
  isFallback: boolean;
  providerName: string | null;
  modelName: string | null;
  executiveSummary: string;
  summaryCounts: SummaryCounts;
  alerts: AlertItemResponse[];
}

export interface AnalyzeStockAlertsPayload {
  targetCoverDays?: number;
  maxItems?: number;
  forceRefresh?: boolean;
}

export interface AlertStatusUpdateResponse {
  alertId: number;
  alertStatus: AlertStatus;
  handledBy: string;
  handledAt: string;
}

export const aiAlertApi = {
  async getLatestAlerts(status?: AlertStatus): Promise<StockAlertAnalysisResponse> {
    const response = await axiosClient.get<ApiResponse<StockAlertAnalysisResponse>>(
      '/api/v1/ai/stock-alerts',
      {
        params: {
          status: status ?? undefined,
        },
      }
    );
    return unwrapResponse(response);
  },

  async analyzeStockAlerts(
    payload: AnalyzeStockAlertsPayload = {}
  ): Promise<StockAlertAnalysisResponse> {
    const response = await axiosClient.post<ApiResponse<StockAlertAnalysisResponse>>(
      '/api/v1/ai/stock-alerts/analyze',
      {
        targetCoverDays: payload.targetCoverDays ?? 14,
        maxItems: payload.maxItems ?? 20,
        forceRefresh: payload.forceRefresh ?? false,
      },
      { timeout: 45_000 }
    );
    return unwrapResponse(response);
  },

  async updateAlertStatus(
    alertId: number,
    alertStatus: AlertStatus
  ): Promise<AlertStatusUpdateResponse> {
    const response = await axiosClient.patch<ApiResponse<AlertStatusUpdateResponse>>(
      `/api/v1/ai/stock-alerts/${alertId}/status`,
      { alertStatus }
    );
    return unwrapResponse(response);
  },
};
