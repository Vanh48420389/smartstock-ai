import { axiosClient, unwrapResponse } from '@/shared/api/axiosClient';
import type { ApiResponse } from '@/shared/types/api';

export interface DailyMovementPoint {
  date: string;
  totalInQty: number;
  totalOutQty: number;
  totalInValue: number | null;
  totalOutValue: number;
}

export interface UrgentProductItem {
  productId: number;
  sku: string;
  name: string;
  unit: string;
  currentStock: number;
  minStockThreshold: number;
  soldLast7d: number;
  soldLast30d: number;
}

export interface DashboardSummaryResponse {
  totalActiveProducts: number;
  lowStockCount: number;
  outOfStockCount: number;
  totalInventoryUnits: number;
  totalInventoryCostValue: number | null;
  todayReceiptsCount: number;
  todayIssuesCount: number;
  last7dReceiptsCount: number;
  last7dIssuesCount: number;
  chartDays: number;
  dailyMovements: DailyMovementPoint[];
  topUrgentProducts: UrgentProductItem[];
}

export interface ReplayProductItem {
  id: number;
  sku: string;
  name: string;
  category: string | null;
  unit: string;
  currentStock: number;
  minStockThreshold: number;
}

export interface DailyProductDelta {
  date: string;
  productId: number;
  netChange: number;
  inQty: number;
  outQty: number;
}

export interface WarehouseReplayResponse {
  days: number;
  startDate: string;
  endDate: string;
  timelineDates: string[];
  products: ReplayProductItem[];
  dailyDeltas: DailyProductDelta[];
}

export const dashboardApi = {
  async getSummary(days = 14): Promise<DashboardSummaryResponse> {
    const response = await axiosClient.get<ApiResponse<DashboardSummaryResponse>>(
      '/api/v1/dashboard/summary',
      {
        params: { days },
      }
    );
    return unwrapResponse(response);
  },

  async getWarehouseReplay(days = 30): Promise<WarehouseReplayResponse> {
    const response = await axiosClient.get<ApiResponse<WarehouseReplayResponse>>(
      '/api/v1/dashboard/warehouse-replay',
      {
        params: { days },
      }
    );
    return unwrapResponse(response);
  },
};
