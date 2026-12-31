import { describe, expect, it } from 'vitest';
import type { WarehouseReplayResponse } from '@/features/dashboard/dashboardApi';
import {
  computeHeatColor,
  computeReplaySnapshot,
  getRackCameraTarget,
  getRackPosition,
  searchWarehouseProducts,
} from '@/features/warehouse-3d/warehouseDigitalTwinHelpers';

function makeReplayFixture(): WarehouseReplayResponse {
  return {
    days: 5,
    startDate: '2026-12-26',
    endDate: '2026-12-30',
    timelineDates: [
      '2026-12-26',
      '2026-12-27',
      '2026-12-28',
      '2026-12-29',
      '2026-12-30',
    ],
    products: [
      {
        id: 1,
        sku: 'VNM-180ML',
        name: 'Sữa tươi Vinamilk 100% ít đường 180ml',
        category: 'Sữa & Chế phẩm',
        unit: 'hộp',
        currentStock: 30,
        minStockThreshold: 20,
      },
      {
        id: 2,
        sku: 'AQUA-500ML',
        name: 'Nước suối Aquafina 500ml',
        category: 'Đồ uống',
        unit: 'chai',
        currentStock: 100,
        minStockThreshold: 25,
      },
      {
        id: 3,
        sku: 'MISC-01',
        name: 'Sản phẩm khác',
        category: '   ',
        unit: 'cái',
        currentStock: 0,
        minStockThreshold: 5,
      },
    ],
    dailyDeltas: [
      // Product 1: +50 on 2026-12-27, -20 on 2026-12-29 => end stock = 30
      { date: '2026-12-27', productId: 1, netChange: 50, inQty: 50, outQty: 0 },
      { date: '2026-12-29', productId: 1, netChange: -20, inQty: 0, outQty: 20 },
      // Product 2: -40 on 2026-12-28 => earlier stock was 140
      { date: '2026-12-28', productId: 2, netChange: -40, inQty: 0, outQty: 40 },
    ],
  };
}

describe('computeReplaySnapshot', () => {
  it('reconstructs exact historical end-of-day stock backwards from currentStock', () => {
    const fixture = makeReplayFixture();

    // Day 0 (2026-12-26): before +50 and -20 => p1 = 30 - (50 - 20) = 0; p2 = 100 - (-40) = 140
    const day0 = computeReplaySnapshot(fixture, 0);
    expect(day0.date).toBe('2026-12-26');
    expect(day0.products.find((p) => p.id === 1)?.stockAtDate).toBe(0);
    expect(day0.products.find((p) => p.id === 2)?.stockAtDate).toBe(140);
    expect(day0.dayInQty).toBe(0);
    expect(day0.dayOutQty).toBe(0);

    // Day 1 (2026-12-27): after +50, before -20 => p1 = 30 - (-20) = 50
    const day1 = computeReplaySnapshot(fixture, 1);
    expect(day1.products.find((p) => p.id === 1)?.stockAtDate).toBe(50);
    expect(day1.dayInQty).toBe(50);
    expect(day1.dayOutQty).toBe(0);

    // Day 4 (2026-12-30): matches currentStock exactly
    const day4 = computeReplaySnapshot(fixture, 4);
    expect(day4.products.find((p) => p.id === 1)?.stockAtDate).toBe(30);
    expect(day4.products.find((p) => p.id === 2)?.stockAtDate).toBe(100);
    expect(day4.totalUnits).toBe(130);
    expect(day4.outOfStockCount).toBe(1);
    expect(day4.zones.find((z) => z.category === 'Khác')?.status).toBe('CRITICAL');
  });

  it('normalizes rolling 7d sold7d and heatScore across zones', () => {
    const snapshot = computeReplaySnapshot(makeReplayFixture(), 4);
    const drinkZone = snapshot.zones.find((z) => z.category === 'Đồ uống');
    const milkZone = snapshot.zones.find((z) => z.category === 'Sữa & Chế phẩm');
    const miscZone = snapshot.zones.find((z) => z.category === 'Khác');

    expect(drinkZone?.sold7d).toBe(40);
    expect(drinkZone?.heatScore).toBe(1);
    expect(milkZone?.sold7d).toBe(20);
    expect(milkZone?.heatScore).toBe(0.5);
    expect(miscZone?.sold7d).toBe(0);
    expect(miscZone?.heatScore).toBe(0);
  });

  it('clamps out-of-range dateIndex and handles empty timelineDates', () => {
    const fixture = makeReplayFixture();
    expect(computeReplaySnapshot(fixture, -10).dayIndex).toBe(0);
    expect(computeReplaySnapshot(fixture, 999).dayIndex).toBe(4);

    const empty = computeReplaySnapshot({ ...fixture, timelineDates: [], dailyDeltas: [] }, 0);
    expect(empty.totalDays).toBe(0);
    expect(empty.zones).toEqual([]);
  });
});

describe('searchWarehouseProducts', () => {
  it('matches Vietnamese text without diacritics and ranks SKU prefix matches first', () => {
    const snapshot = computeReplaySnapshot(makeReplayFixture(), 4);

    const byName = searchWarehouseProducts(snapshot.products, 'sua tuoi');
    expect(byName[0]?.sku).toBe('VNM-180ML');

    const bySku = searchWarehouseProducts(snapshot.products, 'vnm-180');
    expect(bySku[0]?.sku).toBe('VNM-180ML');

    const byCategory = searchWarehouseProducts(snapshot.products, 'do uong');
    expect(byCategory[0]?.sku).toBe('AQUA-500ML');
  });
});

describe('computeHeatColor & rack camera targeting', () => {
  it('maps heat scores to distinct palette thresholds', () => {
    expect(computeHeatColor(0)).toBe('#38BDF8');
    expect(computeHeatColor(0.3)).toBe('#14B8A6');
    expect(computeHeatColor(0.6)).toBe('#F59E0B');
    expect(computeHeatColor(0.9)).toBe('#EF4444');
  });

  it('computes deterministic camera target offset relative to rack position', () => {
    const rackPos = getRackPosition(1, 5);
    const cam = getRackCameraTarget(1, 5);
    expect(cam.lookAt[0]).toBe(rackPos[0]);
    expect(cam.lookAt[2]).toBe(rackPos[2]);
    expect(cam.pos[2]).toBeGreaterThan(rackPos[2]);
  });
});
