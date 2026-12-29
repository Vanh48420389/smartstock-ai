import { describe, expect, it } from 'vitest';
import { ApiError } from '@/shared/types/api';
import {
  extractErrorMessage,
  formatDate,
  formatDateTime,
  formatNumber,
  formatVnd,
} from '@/shared/utils/format';

describe('formatVnd', () => {
  it('formats VND currency with Vietnamese thousand separators', () => {
    expect(formatVnd(150000)).toBe('150.000 ₫');
    expect(formatVnd(1250000)).toBe('1.250.000 ₫');
    expect(formatVnd(0)).toBe('0 ₫');
    expect(formatVnd(-25000)).toBe('-25.000 ₫');
  });

  it('handles numeric strings, decimals, and nullish values safely', () => {
    expect(formatVnd('3450.5')).toBe('3.450,5 ₫');
    expect(formatVnd(null)).toBe('0 ₫');
    expect(formatVnd(undefined)).toBe('0 ₫');
    expect(formatVnd('')).toBe('0 ₫');
    expect(formatVnd(Number.NaN)).toBe('0 ₫');
  });
});

describe('formatNumber & date formatters', () => {
  it('formats numbers using vi-VN locale', () => {
    expect(formatNumber(12000)).toBe('12.000');
    expect(formatNumber(null)).toBe('0');
  });

  it('formats valid dates and returns dash for invalid/empty dates', () => {
    expect(formatDate('2026-12-09T15:25:00')).toBe('09/12/2026');
    expect(formatDateTime('2026-12-09T15:25:00')).toBe('09/12/2026 15:25');
    expect(formatDate(null)).toBe('—');
    expect(formatDateTime('not-a-date')).toBe('—');
  });
});

describe('extractErrorMessage', () => {
  it('formats ApiError with and without field details', () => {
    const simpleError = new ApiError({
      status: 404,
      code: 'RESOURCE_NOT_FOUND',
      message: 'Không tìm thấy sản phẩm',
    });
    expect(extractErrorMessage(simpleError)).toBe('Không tìm thấy sản phẩm');

    const stockError = new ApiError({
      status: 409,
      code: 'INSUFFICIENT_STOCK',
      message: 'Không đủ tồn kho để xuất hàng cho 1 sản phẩm',
      errors: [
        {
          field: 'items[0].quantity',
          code: 'STOCK_NOT_ENOUGH',
          message: 'Sản phẩm AQUA-500ML chỉ còn 6 chai, yêu cầu xuất 10 chai',
        },
      ],
    });
    expect(extractErrorMessage(stockError)).toBe(
      'Không đủ tồn kho để xuất hàng cho 1 sản phẩm (Sản phẩm AQUA-500ML chỉ còn 6 chai, yêu cầu xuất 10 chai)'
    );
  });

  it('deduplicates identical ApiError detail message', () => {
    const dupError = new ApiError({
      status: 400,
      code: 'VALIDATION_ERROR',
      message: 'Tên đăng nhập đã tồn tại',
      errors: [{ field: 'username', code: 'DUPLICATE', message: 'Tên đăng nhập đã tồn tại' }],
    });
    expect(extractErrorMessage(dupError)).toBe('Tên đăng nhập đã tồn tại');
  });

  it('handles generic errors and fallback text', () => {
    expect(extractErrorMessage(new Error('Network Timeout'))).toBe('Network Timeout');
    expect(extractErrorMessage('Lỗi trực tiếp')).toBe('Lỗi trực tiếp');
    expect(extractErrorMessage(null, 'Lỗi mặc định')).toBe('Lỗi mặc định');
  });
});
