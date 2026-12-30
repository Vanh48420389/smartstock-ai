import { describe, expect, it } from 'vitest';
import type { ProductResponse } from '@/features/products/productApi';
import { buildWarehouseZones } from '@/features/dashboard/warehouse3dHelpers';

function makeProduct(overrides: Partial<ProductResponse> = {}): ProductResponse {
  return {
    id: 1,
    sku: 'SKU-01',
    barcode: null,
    name: 'Sản phẩm mẫu',
    category: 'Đồ uống',
    unit: 'chai',
    importPrice: 5000,
    sellPrice: 8000,
    currentStock: 50,
    minStockThreshold: 10,
    description: null,
    isLowStock: false,
    isActive: true,
    version: 0,
    createdAt: '2026-12-01T00:00:00Z',
    updatedAt: '2026-12-01T00:00:00Z',
    ...overrides,
  };
}

describe('buildWarehouseZones', () => {
  it('returns empty array when no active products exist', () => {
    expect(buildWarehouseZones([])).toEqual([]);
    expect(buildWarehouseZones([makeProduct({ isActive: false })])).toEqual([]);
  });

  it('groups active products by category and classifies CRITICAL, WARNING, and HEALTHY zones', () => {
    const products: ProductResponse[] = [
      makeProduct({ id: 1, sku: 'DRK-1', category: 'Đồ uống', currentStock: 0, minStockThreshold: 20 }),
      makeProduct({ id: 2, sku: 'DRK-2', category: 'Đồ uống', currentStock: 10, minStockThreshold: 20 }),
      makeProduct({ id: 3, sku: 'MLK-1', category: 'Sữa', currentStock: 8, minStockThreshold: 15 }),
      makeProduct({ id: 4, sku: 'SNK-1', category: 'Bánh kẹo', currentStock: 120, minStockThreshold: 20 }),
      makeProduct({ id: 5, sku: 'OLD-1', category: 'Bánh kẹo', currentStock: 0, isActive: false }),
    ];

    const zones = buildWarehouseZones(products);
    expect(zones).toHaveLength(3);

    const snack = zones.find((z) => z.category === 'Bánh kẹo');
    const drink = zones.find((z) => z.category === 'Đồ uống');
    const milk = zones.find((z) => z.category === 'Sữa');

    expect(snack?.status).toBe('HEALTHY');
    expect(snack?.skuCount).toBe(1);
    expect(snack?.totalUnits).toBe(120);
    expect(snack?.crateCount).toBe(12);

    expect(drink?.status).toBe('CRITICAL');
    expect(drink?.outOfStockCount).toBe(1);
    expect(drink?.lowStockCount).toBe(1);
    expect(drink?.products[0]?.sku).toBe('DRK-1');

    expect(milk?.status).toBe('WARNING');
    expect(milk?.lowStockCount).toBe(1);
    expect(milk?.crateCount).toBeGreaterThanOrEqual(1);
  });

  it('groups blank category products under Khác and never includes cost fields', () => {
    const zones = buildWarehouseZones([
      makeProduct({ id: 10, sku: 'MISC-1', category: '   ', currentStock: 0, minStockThreshold: 5 }),
    ]);

    expect(zones).toHaveLength(1);
    expect(zones[0]?.category).toBe('Khác');
    expect(zones[0]?.crateCount).toBe(0);
    expect('importPrice' in (zones[0]?.products[0] ?? {})).toBe(false);
  });
});
