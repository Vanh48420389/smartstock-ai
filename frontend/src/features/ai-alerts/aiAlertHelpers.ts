import type {
  AlertItemResponse,
  AlertReasonCode,
  AlertStatus,
  UrgencyLevel,
} from '@/features/ai-alerts/aiAlertApi';
import type { ReceiptPrefillItem } from '@/features/receipts/receiptApi';

export interface UrgencyMeta {
  label: string;
  color: string;
  sortRank: number;
}

export interface SimpleTagMeta {
  label: string;
  color: string;
}

const URGENCY_META: Record<UrgencyLevel, UrgencyMeta> = {
  CRITICAL: { label: 'Khẩn cấp', color: 'red', sortRank: 1 },
  HIGH: { label: 'Cao', color: 'orange', sortRank: 2 },
  MEDIUM: { label: 'Trung bình', color: 'gold', sortRank: 3 },
};

const REASON_CODE_META: Record<AlertReasonCode, SimpleTagMeta> = {
  OUT_OF_STOCK: { label: 'Hết hàng', color: 'red' },
  SALES_SPIKE: { label: 'Tăng bán đột biến', color: 'volcano' },
  PROJECTED_STOCKOUT: { label: 'Dự báo hết hàng', color: 'orange' },
  BELOW_THRESHOLD_STEADY: { label: 'Dưới ngưỡng', color: 'gold' },
  SLOW_MOVING_LOW_STOCK: { label: 'Bán chậm tồn thấp', color: 'default' },
};

const ALERT_STATUS_META: Record<AlertStatus, SimpleTagMeta> = {
  OPEN: { label: 'Chờ xử lý', color: 'processing' },
  ACKNOWLEDGED: { label: 'Đã xem', color: 'blue' },
  ORDERED: { label: 'Đã đặt hàng', color: 'success' },
  DISMISSED: { label: 'Đã bỏ qua', color: 'default' },
};

export const TARGET_COVER_DAY_OPTIONS = [
  { value: 7, label: '7 ngày tồn kho' },
  { value: 14, label: '14 ngày tồn kho' },
  { value: 30, label: '30 ngày tồn kho' },
] as const;

export const ALERT_STATUS_FILTER_OPTIONS: Array<{ value: AlertStatus | 'ALL'; label: string }> = [
  { value: 'ALL', label: 'Tất cả trạng thái' },
  { value: 'OPEN', label: 'Chờ xử lý' },
  { value: 'ACKNOWLEDGED', label: 'Đã xem' },
  { value: 'ORDERED', label: 'Đã đặt hàng' },
  { value: 'DISMISSED', label: 'Đã bỏ qua' },
];

export function getUrgencyMeta(level: UrgencyLevel): UrgencyMeta {
  return URGENCY_META[level];
}

export function getReasonCodeMeta(code: AlertReasonCode): SimpleTagMeta {
  return REASON_CODE_META[code];
}

export function getAlertStatusMeta(status: AlertStatus): SimpleTagMeta {
  return ALERT_STATUS_META[status];
}

export function formatVelocityTrend(velocityChangePct: number | null | undefined): string {
  if (
    velocityChangePct === null ||
    velocityChangePct === undefined ||
    !Number.isFinite(velocityChangePct)
  ) {
    return '—';
  }
  const sign = velocityChangePct > 0 ? '+' : '';
  const formatted = velocityChangePct.toLocaleString('vi-VN', {
    minimumFractionDigits: 1,
    maximumFractionDigits: 1,
  });
  return `${sign}${formatted}%`;
}

export function getVelocityTrendColor(velocityChangePct: number | null | undefined): string {
  if (
    velocityChangePct === null ||
    velocityChangePct === undefined ||
    !Number.isFinite(velocityChangePct)
  ) {
    return 'default';
  }
  if (velocityChangePct >= 30) {
    return 'volcano';
  }
  if (velocityChangePct > 0) {
    return 'orange';
  }
  if (velocityChangePct < -15) {
    return 'cyan';
  }
  return 'default';
}

export function formatDailyVelocity(value: number | null | undefined): string {
  if (value === null || value === undefined || !Number.isFinite(value)) {
    return '0';
  }
  return value.toLocaleString('vi-VN', {
    minimumFractionDigits: 0,
    maximumFractionDigits: 1,
  });
}

export function formatEstimatedDaysLeft(
  estimatedDaysLeft: number | null | undefined,
  currentStock?: number
): string {
  if (typeof currentStock === 'number' && currentStock <= 0) {
    return 'Hết hàng';
  }
  if (
    estimatedDaysLeft === null ||
    estimatedDaysLeft === undefined ||
    !Number.isFinite(estimatedDaysLeft)
  ) {
    return 'Chưa có bán';
  }
  if (estimatedDaysLeft <= 0) {
    return 'Hết hàng';
  }
  return `${estimatedDaysLeft.toLocaleString('vi-VN', {
    minimumFractionDigits: 1,
    maximumFractionDigits: 1,
  })} ngày`;
}

export function buildReceiptPrefillItems(
  alerts: ReadonlyArray<
    Pick<
      AlertItemResponse,
      'productId' | 'sku' | 'productName' | 'unit' | 'currentStock' | 'suggestedReorderQty'
    >
  >
): ReceiptPrefillItem[] {
  return alerts.map((alert) => ({
    productId: alert.productId,
    sku: alert.sku,
    productName: alert.productName,
    unit: alert.unit,
    currentStock: alert.currentStock,
    quantity: Math.max(1, Math.trunc(alert.suggestedReorderQty)),
    unitPrice: null,
  }));
}
