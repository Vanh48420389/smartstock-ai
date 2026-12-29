import dayjs from 'dayjs';
import type {
  DailyMovementPoint,
  DashboardSummaryResponse,
  UrgentProductItem,
} from '@/features/dashboard/dashboardApi';
import type { ReceiptPrefillItem } from '@/features/receipts/receiptApi';
import { formatNumber, formatVnd } from '@/shared/utils/format';

export type ChartDaysOption = 7 | 14 | 30;

export const CHART_DAYS_OPTIONS: ReadonlyArray<{ label: string; value: ChartDaysOption }> = [
  { label: '7 ngày', value: 7 },
  { label: '14 ngày', value: 14 },
  { label: '30 ngày', value: 30 },
];

export type UrgentSeverity = 'OUT_OF_STOCK' | 'LOW_STOCK' | 'EARLY_WARNING';

export interface UrgentSeverityMeta {
  severity: UrgentSeverity;
  label: string;
  color: string;
}

export interface ChartMovementDatum {
  date: string;
  shortDate: string;
  totalInQty: number;
  totalOutQty: number;
  totalInValue: number | null;
  totalOutValue: number;
}

export function formatShortDate(isoDate: string | null | undefined): string {
  if (!isoDate) {
    return '—';
  }
  const trimmed = isoDate.trim();
  const isoMatch = /^(\d{4})-(\d{2})-(\d{2})$/.exec(trimmed);
  if (isoMatch) {
    const year = Number(isoMatch[1]);
    const month = Number(isoMatch[2]);
    const day = Number(isoMatch[3]);
    if (month >= 1 && month <= 12 && day >= 1 && day <= 31 && year >= 1900) {
      return `${isoMatch[3]}/${isoMatch[2]}`;
    }
    return '—';
  }
  const parsed = dayjs(trimmed);
  return parsed.isValid() ? parsed.format('DD/MM') : '—';
}

export function classifyUrgentProduct(
  item: Pick<UrgentProductItem, 'currentStock' | 'minStockThreshold'>
): UrgentSeverityMeta {
  if (item.currentStock <= 0) {
    return {
      severity: 'OUT_OF_STOCK',
      label: 'Hết hàng',
      color: 'red',
    };
  }
  if (item.currentStock <= item.minStockThreshold) {
    return {
      severity: 'LOW_STOCK',
      label: 'Sắp hết',
      color: 'orange',
    };
  }
  return {
    severity: 'EARLY_WARNING',
    label: 'Cảnh báo sớm',
    color: 'gold',
  };
}

export function shouldShowInventoryCostValue(
  isAdmin: boolean,
  summary: Pick<DashboardSummaryResponse, 'totalInventoryCostValue'> | null | undefined
): boolean {
  if (!isAdmin || !summary) {
    return false;
  }
  if (summary.totalInventoryCostValue === null || summary.totalInventoryCostValue === undefined) {
    return false;
  }
  return Number.isFinite(Number(summary.totalInventoryCostValue));
}

export function buildMovementChartData(
  points: ReadonlyArray<DailyMovementPoint> | undefined,
  includeCostValues: boolean
): ChartMovementDatum[] {
  if (!points || points.length === 0) {
    return [];
  }
  return points.map((point) => ({
    date: point.date,
    shortDate: formatShortDate(point.date),
    totalInQty: Number.isFinite(Number(point.totalInQty)) ? Number(point.totalInQty) : 0,
    totalOutQty: Number.isFinite(Number(point.totalOutQty)) ? Number(point.totalOutQty) : 0,
    totalInValue:
      includeCostValues && point.totalInValue !== null && point.totalInValue !== undefined
        ? Number(point.totalInValue)
        : null,
    totalOutValue: Number.isFinite(Number(point.totalOutValue)) ? Number(point.totalOutValue) : 0,
  }));
}

export function hasMovementActivity(
  points: ReadonlyArray<Pick<DailyMovementPoint, 'totalInQty' | 'totalOutQty'>>
): boolean {
  return points.some((point) => point.totalInQty > 0 || point.totalOutQty > 0);
}

export function formatKpiCount(value: number | null | undefined): string {
  return formatNumber(value ?? 0);
}

export function formatKpiCost(value: number | null | undefined): string {
  return formatVnd(value ?? 0);
}

export function buildUrgentReceiptPrefill(item: UrgentProductItem): ReceiptPrefillItem {
  const targetStock = Math.max(
    item.minStockThreshold * 2,
    item.soldLast7d * 2,
    item.minStockThreshold + 1
  );
  const quantity = Math.max(1, targetStock - item.currentStock);
  return {
    productId: item.productId,
    sku: item.sku,
    productName: item.name,
    unit: item.unit,
    currentStock: item.currentStock,
    quantity,
    unitPrice: null,
    note: `Bổ sung hàng từ Tổng quan kho (tồn: ${item.currentStock}/${item.minStockThreshold})`,
  };
}
