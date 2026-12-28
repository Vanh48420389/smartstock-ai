import { describe, expect, it } from 'vitest';
import {
  buildReceiptPrefillItems,
  formatDailyVelocity,
  formatEstimatedDaysLeft,
  formatVelocityTrend,
  getAlertStatusMeta,
  getReasonCodeMeta,
  getUrgencyMeta,
  getVelocityTrendColor,
} from '@/features/ai-alerts/aiAlertHelpers';

describe('aiAlertHelpers', () => {
  it('maps urgency levels, reason codes, and alert statuses to Vietnamese labels & colors', () => {
    expect(getUrgencyMeta('CRITICAL')).toEqual({
      label: 'Khẩn cấp',
      color: 'red',
      sortRank: 1,
    });
    expect(getUrgencyMeta('HIGH').color).toBe('orange');
    expect(getUrgencyMeta('MEDIUM').color).toBe('gold');

    expect(getReasonCodeMeta('SALES_SPIKE').label).toBe('Tăng bán đột biến');
    expect(getReasonCodeMeta('OUT_OF_STOCK').label).toBe('Hết hàng');
    expect(getReasonCodeMeta('PROJECTED_STOCKOUT').label).toBe('Dự báo hết hàng');
    expect(getReasonCodeMeta('BELOW_THRESHOLD_STEADY').label).toBe('Dưới ngưỡng');
    expect(getReasonCodeMeta('SLOW_MOVING_LOW_STOCK').label).toBe('Bán chậm tồn thấp');

    expect(getAlertStatusMeta('OPEN').color).toBe('processing');
    expect(getAlertStatusMeta('ACKNOWLEDGED').label).toBe('Đã xem');
    expect(getAlertStatusMeta('ORDERED').color).toBe('success');
    expect(getAlertStatusMeta('DISMISSED').color).toBe('default');
  });

  it('formats velocity trends in vi-VN with explicit sign and comma decimal', () => {
    expect(formatVelocityTrend(84.1)).toBe('+84,1%');
    expect(formatVelocityTrend(84.14)).toBe('+84,1%');
    expect(formatVelocityTrend(-12.5)).toBe('-12,5%');
    expect(formatVelocityTrend(0)).toBe('0,0%');
    expect(formatVelocityTrend(null)).toBe('—');
    expect(formatVelocityTrend(undefined)).toBe('—');

    expect(getVelocityTrendColor(45)).toBe('volcano');
    expect(getVelocityTrendColor(10)).toBe('orange');
    expect(getVelocityTrendColor(-20)).toBe('cyan');
    expect(getVelocityTrendColor(0)).toBe('default');
  });

  it('formats daily velocity and estimated days left accurately', () => {
    expect(formatDailyVelocity(3.5)).toBe('3,5');
    expect(formatDailyVelocity(null)).toBe('0');

    expect(formatEstimatedDaysLeft(1.7, 5)).toBe('1,7 ngày');
    expect(formatEstimatedDaysLeft(0, 0)).toBe('Hết hàng');
    expect(formatEstimatedDaysLeft(5, 0)).toBe('Hết hàng');
    expect(formatEstimatedDaysLeft(null, 4)).toBe('Chưa có bán');
  });

  it('builds ReceiptCreatePage prefill payloads preserving metadata and clamping qty >= 1', () => {
    const prefill = buildReceiptPrefillItems([
      {
        productId: 101,
        sku: 'MILK-1L',
        productName: 'Sữa tươi tiệt trùng 1L',
        unit: 'hộp',
        currentStock: 3,
        suggestedReorderQty: 48,
      },
      {
        productId: 102,
        sku: 'SALT-500G',
        productName: 'Muối tinh 500g',
        unit: 'gói',
        currentStock: 1,
        suggestedReorderQty: 0,
      },
    ]);

    expect(prefill).toEqual([
      {
        productId: 101,
        sku: 'MILK-1L',
        productName: 'Sữa tươi tiệt trùng 1L',
        unit: 'hộp',
        currentStock: 3,
        quantity: 48,
        unitPrice: null,
      },
      {
        productId: 102,
        sku: 'SALT-500G',
        productName: 'Muối tinh 500g',
        unit: 'gói',
        currentStock: 1,
        quantity: 1,
        unitPrice: null,
      },
    ]);
  });
});
