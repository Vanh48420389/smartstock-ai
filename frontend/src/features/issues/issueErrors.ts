import { isApiError, type FieldErrorDetail } from '@/shared/types/api';
import { formatNumber } from '@/shared/utils/format';

export interface StockShortfallItem {
  field: string | null;
  productId: number | null;
  sku: string;
  availableStock: number;
  requestedQuantity: number;
  shortfallQuantity: number;
  message: string;
}

export interface InsufficientStockBreakdown {
  summaryMessage: string;
  shortfalls: StockShortfallItem[];
}

function toOptionalFiniteNumber(value: unknown): number | null {
  if (typeof value === 'number' && Number.isFinite(value)) {
    return value;
  }
  if (typeof value === 'string' && value.trim().length > 0) {
    const parsed = Number(value);
    return Number.isFinite(parsed) ? parsed : null;
  }
  return null;
}

function parseFieldShortfall(detail: FieldErrorDetail): StockShortfallItem | null {
  const meta = detail.meta ?? null;
  const productId = toOptionalFiniteNumber(meta?.productId);
  const availableStock = toOptionalFiniteNumber(meta?.availableStock);
  const requestedQuantity = toOptionalFiniteNumber(meta?.requestedQuantity);
  const rawSku = typeof meta?.sku === 'string' ? meta.sku.trim() : '';

  if (availableStock === null || requestedQuantity === null) {
    if (detail.code === 'STOCK_NOT_ENOUGH') {
      return {
        field: detail.field,
        productId,
        sku: rawSku || 'N/A',
        availableStock: 0,
        requestedQuantity: 0,
        shortfallQuantity: 0,
        message: detail.message,
      };
    }
    return null;
  }

  const safeAvailable = Math.max(0, availableStock);
  const safeRequested = Math.max(0, requestedQuantity);
  const shortfallQuantity = Math.max(0, safeRequested - safeAvailable);

  return {
    field: detail.field,
    productId,
    sku: rawSku || 'N/A',
    availableStock: safeAvailable,
    requestedQuantity: safeRequested,
    shortfallQuantity,
    message: detail.message,
  };
}

export function isInsufficientStockError(error: unknown): boolean {
  return isApiError(error) && error.code === 'INSUFFICIENT_STOCK';
}

/**
 * Extracts structured per-SKU shortfall details from backend 409 INSUFFICIENT_STOCK responses.
 * Returns null if the error is not an INSUFFICIENT_STOCK ApiError.
 */
export function parseInsufficientStockError(error: unknown): InsufficientStockBreakdown | null {
  if (!isInsufficientStockError(error) || !isApiError(error)) {
    return null;
  }

  const shortfalls = error.errors
    .map(parseFieldShortfall)
    .filter((item): item is StockShortfallItem => item !== null);

  return {
    summaryMessage: error.message || 'Không đủ tồn kho để thực hiện giao dịch.',
    shortfalls,
  };
}

export function formatShortfallItem(item: StockShortfallItem): string {
  if (item.requestedQuantity <= 0 && item.availableStock <= 0 && item.message) {
    return item.message;
  }
  return `SKU ${item.sku}: tồn hiện tại ${formatNumber(item.availableStock)}, yêu cầu ${formatNumber(item.requestedQuantity)} (thiếu ${formatNumber(item.shortfallQuantity)})`;
}
