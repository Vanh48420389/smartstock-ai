import { describe, expect, it } from 'vitest';
import {
  buildMovementChartData,
  buildUrgentReceiptPrefill,
  classifyUrgentProduct,
  formatKpiCost,
  formatKpiCount,
  formatShortDate,
  hasMovementActivity,
  shouldShowInventoryCostValue,
} from '@/features/dashboard/dashboardHelpers';

describe('dashboardHelpers', () => {
  it('formats ISO date strings to DD/MM and handles invalid inputs safely', () => {
    expect(formatShortDate('2026-12-29')).toBe('29/12');
    expect(formatShortDate('2026-01-05')).toBe('05/01');
    expect(formatShortDate('invalid-date')).toBe('—');
    expect(formatShortDate('2026-13-40')).toBe('—');
    expect(formatShortDate(null)).toBe('—');
    expect(formatShortDate('')).toBe('—');
  });

  it('classifies urgent product severity accurately', () => {
    expect(classifyUrgentProduct({ currentStock: 0, minStockThreshold: 10 })).toEqual({
      severity: 'OUT_OF_STOCK',
      label: 'Hết hàng',
      color: 'red',
    });
    expect(classifyUrgentProduct({ currentStock: -1, minStockThreshold: 5 }).severity).toBe(
      'OUT_OF_STOCK'
    );
    expect(classifyUrgentProduct({ currentStock: 5, minStockThreshold: 10 })).toEqual({
      severity: 'LOW_STOCK',
      label: 'Sắp hết',
      color: 'orange',
    });
    expect(classifyUrgentProduct({ currentStock: 10, minStockThreshold: 10 }).severity).toBe(
      'LOW_STOCK'
    );
    expect(classifyUrgentProduct({ currentStock: 11, minStockThreshold: 10 })).toEqual({
      severity: 'EARLY_WARNING',
      label: 'Cảnh báo sớm',
      color: 'gold',
    });
  });

  it('enforces RBAC cost visibility strictly for ADMIN with non-null cost value', () => {
    expect(shouldShowInventoryCostValue(true, { totalInventoryCostValue: 1500000 })).toBe(true);
    expect(shouldShowInventoryCostValue(true, { totalInventoryCostValue: 0 })).toBe(true);
    expect(shouldShowInventoryCostValue(true, { totalInventoryCostValue: null })).toBe(false);
    expect(shouldShowInventoryCostValue(false, { totalInventoryCostValue: 1500000 })).toBe(false);
    expect(shouldShowInventoryCostValue(false, { totalInventoryCostValue: null })).toBe(false);
    expect(shouldShowInventoryCostValue(true, undefined)).toBe(false);
  });

  it('builds chart data with short dates and strips totalInValue when includeCostValues is false', () => {
    const raw = [
      {
        date: '2026-12-28',
        totalInQty: 12,
        totalOutQty: 5,
        totalInValue: 600000,
        totalOutValue: 450000,
      },
      {
        date: '2026-12-29',
        totalInQty: 0,
        totalOutQty: 0,
        totalInValue: 0,
        totalOutValue: 0,
      },
    ];

    const adminSeries = buildMovementChartData(raw, true);
    expect(adminSeries[0]).toEqual({
      date: '2026-12-28',
      shortDate: '28/12',
      totalInQty: 12,
      totalOutQty: 5,
      totalInValue: 600000,
      totalOutValue: 450000,
    });
    expect(adminSeries[1].shortDate).toBe('29/12');
    expect(adminSeries[1].totalInValue).toBe(0);

    const staffSeries = buildMovementChartData(raw, false);
    expect(staffSeries[0].totalInValue).toBeNull();
    expect(staffSeries[0].totalOutValue).toBe(450000);
    expect(staffSeries[1].totalInValue).toBeNull();
  });

  it('detects movement activity and formats KPI values in vi-VN', () => {
    expect(hasMovementActivity([])).toBe(false);
    expect(hasMovementActivity([{ totalInQty: 0, totalOutQty: 0 }])).toBe(false);
    expect(hasMovementActivity([{ totalInQty: 0, totalOutQty: 3 }])).toBe(true);
    expect(hasMovementActivity([{ totalInQty: 1, totalOutQty: 0 }])).toBe(true);

    expect(formatKpiCount(1250)).toBe('1.250');
    expect(formatKpiCount(null)).toBe('0');
    expect(formatKpiCost(1500000)).toBe('1.500.000 ₫');
    expect(formatKpiCost(undefined)).toBe('0 ₫');
  });

  it('builds receipt prefill item from urgent product with positive reorder quantity', () => {
    const prefill = buildUrgentReceiptPrefill({
      productId: 42,
      sku: 'COKE-330',
      name: 'Coca-Cola Lon 330ml',
      unit: 'lon',
      currentStock: 3,
      minStockThreshold: 10,
      soldLast7d: 14,
      soldLast30d: 45,
    });

    expect(prefill).toMatchObject({
      productId: 42,
      sku: 'COKE-330',
      productName: 'Coca-Cola Lon 330ml',
      unit: 'lon',
      currentStock: 3,
      quantity: 25,
      unitPrice: null,
    });

    const healthyPrefill = buildUrgentReceiptPrefill({
      productId: 43,
      sku: 'TEA-500',
      name: 'Trà xanh 500ml',
      unit: 'chai',
      currentStock: 50,
      minStockThreshold: 10,
      soldLast7d: 4,
      soldLast30d: 15,
    });
    expect(healthyPrefill.quantity).toBeGreaterThanOrEqual(1);
  });
});
