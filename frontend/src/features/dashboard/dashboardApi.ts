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
};
