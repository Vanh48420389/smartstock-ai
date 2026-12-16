import { describe, expect, it } from 'vitest';
import {
  formatShortfallItem,
  isInsufficientStockError,
  parseInsufficientStockError,
} from '@/features/issues/issueErrors';
import { canCancelReceipt } from '@/features/receipts/receiptApi';
import { ApiError } from '@/shared/types/api';

describe('issueErrors (409 INSUFFICIENT_STOCK parser & formatter)', () => {
  it('parses structured multi-SKU shortfall breakdown from backend ApiError', () => {
    const apiError = new ApiError({
      status: 409,
      code: 'INSUFFICIENT_STOCK',
      message: 'Không đủ tồn kho để xuất hàng cho 2 sản phẩm',
      errors: [
        {
          field: 'items[0].quantity',
          code: 'STOCK_NOT_ENOUGH',
          message: 'Sản phẩm AQUA-500ML chỉ còn 6, không thể xuất 10',
          meta: {
            productId: 12,
            sku: 'AQUA-500ML',
            availableStock: 6,
            requestedQuantity: 10,
          },
        },
        {
          field: 'items[2].quantity',
          code: 'STOCK_NOT_ENOUGH',
          message: 'Sản phẩm COCA-330ML chỉ còn 0, không thể xuất 24',
          meta: {
            productId: 15,
            sku: 'COCA-330ML',
            availableStock: 0,
            requestedQuantity: 24,
          },
        },
      ],
    });

    expect(isInsufficientStockError(apiError)).toBe(true);
    const breakdown = parseInsufficientStockError(apiError);
    expect(breakdown).toEqual({
      summaryMessage: 'Không đủ tồn kho để xuất hàng cho 2 sản phẩm',
      shortfalls: [
        {
          field: 'items[0].quantity',
          productId: 12,
          sku: 'AQUA-500ML',
          availableStock: 6,
          requestedQuantity: 10,
          shortfallQuantity: 4,
          message: 'Sản phẩm AQUA-500ML chỉ còn 6, không thể xuất 10',
        },
        {
          field: 'items[2].quantity',
          productId: 15,
          sku: 'COCA-330ML',
          availableStock: 0,
          requestedQuantity: 24,
          shortfallQuantity: 24,
          message: 'Sản phẩm COCA-330ML chỉ còn 0, không thể xuất 24',
        },
      ],
    });

    expect(formatShortfallItem(breakdown!.shortfalls[0])).toBe(
      'SKU AQUA-500ML: tồn hiện tại 6, yêu cầu 10 (thiếu 4)'
    );
    expect(formatShortfallItem(breakdown!.shortfalls[1])).toBe(
      'SKU COCA-330ML: tồn hiện tại 0, yêu cầu 24 (thiếu 24)'
    );
  });

  it('handles missing meta on STOCK_NOT_ENOUGH detail and formats large numbers in vi-VN', () => {
    const fallbackError = new ApiError({
      status: 409,
      code: 'INSUFFICIENT_STOCK',
      message: 'Không đủ tồn kho',
      errors: [
        {
          field: 'items[0].quantity',
          code: 'STOCK_NOT_ENOUGH',
          message: 'Sản phẩm MILK-1L không đủ tồn kho',
        },
        {
          field: 'items[1].quantity',
          code: 'STOCK_NOT_ENOUGH',
          message: 'Sản phẩm RICE-5KG chỉ còn 1000, không thể xuất 2500',
          meta: {
            productId: '22',
            sku: 'RICE-5KG',
            availableStock: '1000',
            requestedQuantity: '2500',
          },
        },
      ],
    });

    const parsed = parseInsufficientStockError(fallbackError);
    expect(parsed?.shortfalls).toHaveLength(2);
    expect(formatShortfallItem(parsed!.shortfalls[0])).toBe('Sản phẩm MILK-1L không đủ tồn kho');
    expect(formatShortfallItem(parsed!.shortfalls[1])).toBe(
      'SKU RICE-5KG: tồn hiện tại 1.000, yêu cầu 2.500 (thiếu 1.500)'
    );
  });

  it('returns null for non-INSUFFICIENT_STOCK errors', () => {
    const conflictError = new ApiError({
      status: 409,
      code: 'DUPLICATE_RESOURCE',
      message: 'Mã SKU đã tồn tại',
    });

    expect(isInsufficientStockError(conflictError)).toBe(false);
    expect(parseInsufficientStockError(conflictError)).toBeNull();
    expect(parseInsufficientStockError(new Error('Network error'))).toBeNull();
    expect(parseInsufficientStockError(null)).toBeNull();
  });
});

describe('canCancelReceipt RBAC visibility rules', () => {
  it('allows ADMIN on DRAFT and CONFIRMED, only creator userId on DRAFT, and never on CANCELLED', () => {
    expect(canCancelReceipt({ status: 'DRAFT', createdById: 2 }, true, 1)).toBe(true);
    expect(canCancelReceipt({ status: 'DRAFT', createdById: 2 }, false, 2)).toBe(true);
    // Different userId must be blocked even if another staff happens to share the same fullName
    expect(canCancelReceipt({ status: 'DRAFT', createdById: 2 }, false, 3)).toBe(false);
    expect(canCancelReceipt({ status: 'DRAFT', createdById: 2 }, false, null)).toBe(false);
    expect(canCancelReceipt({ status: 'CONFIRMED', createdById: 2 }, false, 2)).toBe(false);
    expect(canCancelReceipt({ status: 'CONFIRMED', createdById: 2 }, true, 1)).toBe(true);
    expect(canCancelReceipt({ status: 'CANCELLED', createdById: 1 }, true, 1)).toBe(false);
  });
});
