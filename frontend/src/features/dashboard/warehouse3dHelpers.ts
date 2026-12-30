import type { ProductResponse } from '@/features/products/productApi';

export type WarehouseZoneStatus = 'HEALTHY' | 'WARNING' | 'CRITICAL';

export interface WarehouseZoneProductItem {
  id: number;
  sku: string;
  name: string;
  unit: string;
  currentStock: number;
  minStockThreshold: number;
}

export interface WarehouseZoneSummary {
  category: string;
  skuCount: number;
  totalUnits: number;
  lowStockCount: number;
  outOfStockCount: number;
  fillRatio: number;
  crateCount: number;
  status: WarehouseZoneStatus;
  accentColor: string;
  products: WarehouseZoneProductItem[];
}

const ZONE_PALETTE = [
  '#14B8A6', // Teal
  '#38BDF8', // Sky
  '#F59E0B', // Amber
  '#818CF8', // Indigo
  '#F472B6', // Pink
  '#34D399', // Emerald
];

export const ZONE_STATUS_COLORS: Record<WarehouseZoneStatus, string> = {
  HEALTHY: '#10B981',
  WARNING: '#F59E0B',
  CRITICAL: '#EF4444',
};

export const ZONE_STATUS_LABELS: Record<WarehouseZoneStatus, string> = {
  HEALTHY: 'Ổn định',
  WARNING: 'Cần bổ sung',
  CRITICAL: 'Có hàng hết',
};

const MAX_CRATES_PER_RACK = 12;

export function buildWarehouseZones(products: ProductResponse[]): WarehouseZoneSummary[] {
  const activeProducts = products.filter((p) => p.isActive);
  if (activeProducts.length === 0) {
    return [];
  }

  const grouped = new Map<string, ProductResponse[]>();
  for (const product of activeProducts) {
    const rawCategory = product.category?.trim();
    const key = rawCategory && rawCategory.length > 0 ? rawCategory : 'Khác';
    const existing = grouped.get(key);
    if (existing) {
      existing.push(product);
    } else {
      grouped.set(key, [product]);
    }
  }

  const sortedEntries = Array.from(grouped.entries()).sort(([catA], [catB]) =>
    catA.localeCompare(catB, 'vi')
  );

  return sortedEntries.slice(0, 6).map(([category, items], index) => {
    let totalUnits = 0;
    let lowStockCount = 0;
    let outOfStockCount = 0;
    let targetCapacity = 0;

    for (const item of items) {
      totalUnits += item.currentStock;
      const itemTarget = Math.max(item.minStockThreshold * 3, 24);
      targetCapacity += itemTarget;
      if (item.currentStock === 0) {
        outOfStockCount += 1;
      } else if (item.currentStock <= item.minStockThreshold) {
        lowStockCount += 1;
      }
    }

    const rawRatio = targetCapacity > 0 ? totalUnits / targetCapacity : 0;
    const fillRatio = Math.max(0.08, Math.min(1, Number(rawRatio.toFixed(2))));
    const crateCount =
      totalUnits === 0
        ? 0
        : Math.max(1, Math.min(MAX_CRATES_PER_RACK, Math.round(fillRatio * MAX_CRATES_PER_RACK)));

    const status: WarehouseZoneStatus =
      outOfStockCount > 0 ? 'CRITICAL' : lowStockCount > 0 ? 'WARNING' : 'HEALTHY';

    const sortedProducts: WarehouseZoneProductItem[] = [...items]
      .sort((a, b) => {
        const aOut = a.currentStock === 0 ? 0 : a.currentStock <= a.minStockThreshold ? 1 : 2;
        const bOut = b.currentStock === 0 ? 0 : b.currentStock <= b.minStockThreshold ? 1 : 2;
        if (aOut !== bOut) {
          return aOut - bOut;
        }
        if (a.currentStock !== b.currentStock) {
          return a.currentStock - b.currentStock;
        }
        return a.sku.localeCompare(b.sku);
      })
      .map((item) => ({
        id: item.id,
        sku: item.sku,
        name: item.name,
        unit: item.unit,
        currentStock: item.currentStock,
        minStockThreshold: item.minStockThreshold,
      }));

    return {
      category,
      skuCount: items.length,
      totalUnits,
      lowStockCount,
      outOfStockCount,
      fillRatio,
      crateCount,
      status,
      accentColor: ZONE_PALETTE[index % ZONE_PALETTE.length],
      products: sortedProducts,
    };
  });
}
