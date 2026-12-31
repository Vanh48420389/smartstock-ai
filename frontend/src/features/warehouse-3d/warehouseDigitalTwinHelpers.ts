import type { WarehouseReplayResponse } from '@/features/dashboard/dashboardApi';

export type WarehouseStationId =
  | 'overview'
  | 'racks'
  | 'inbound'
  | 'outbound'
  | 'ai-vision'
  | 'ai-alerts'
  | 'ledger';

export type TwinThemeMode = 'daylight' | 'dark';
export type TwinZoneStatus = 'HEALTHY' | 'WARNING' | 'CRITICAL';

export interface CameraTarget {
  pos: [number, number, number];
  lookAt: [number, number, number];
}

export interface WarehouseStationConfig {
  id: Exclude<WarehouseStationId, 'overview'>;
  label: string;
  shortLabel: string;
  description: string;
  position: [number, number, number];
  cameraPos: [number, number, number];
  lookAt: [number, number, number];
  primaryRoute: string;
  secondaryRoute?: string;
  primaryActionLabel: string;
  secondaryActionLabel?: string;
  accentColor: string;
}

export const OVERVIEW_CAMERA: CameraTarget = {
  pos: [0, 11.4, 15.2],
  lookAt: [0, 0.7, 0],
};

export const WAREHOUSE_STATIONS: WarehouseStationConfig[] = [
  {
    id: 'racks',
    label: 'Khu vực Kệ hàng',
    shortLabel: 'Kệ hàng',
    description:
      '5–6 dãy kệ lưu trữ đại diện nhóm ngành hàng thật. Số thùng hàng & màu đèn phản ánh tồn kho hoặc nhiệt tốc độ bán.',
    position: [0, 0, 0],
    cameraPos: [0, 6.2, 8.2],
    lookAt: [0, 1.1, 0],
    primaryRoute: '/products',
    secondaryRoute: '/receipts/new',
    primaryActionLabel: 'Mở danh mục sản phẩm',
    secondaryActionLabel: 'Lập phiếu nhập',
    accentColor: '#0D9488',
  },
  {
    id: 'inbound',
    label: 'Bến Nhập hàng (Inbound Dock)',
    shortLabel: 'Nhập kho',
    description:
      'Khu vực tiếp nhận hàng từ nhà cung cấp, đối chiếu chứng từ và xác nhận tăng tồn kho theo giao dịch ACID.',
    position: [-7.8, 0, -0.8],
    cameraPos: [-12.2, 4.4, 4.8],
    lookAt: [-7.4, 1.0, -0.8],
    primaryRoute: '/receipts',
    secondaryRoute: '/receipts/new',
    primaryActionLabel: 'Danh sách phiếu nhập',
    secondaryActionLabel: '+ Tạo phiếu nhập',
    accentColor: '#0284C7',
  },
  {
    id: 'outbound',
    label: 'Băng chuyền Xuất kho',
    shortLabel: 'Xuất kho',
    description:
      'Dây chuyền đóng gói & xuất bán với cơ chế khóa chống âm kho 3 lớp (tự động chặn HTTP 409 nếu thiếu hàng).',
    position: [7.8, 0, -0.8],
    cameraPos: [12.2, 4.4, 4.8],
    lookAt: [7.4, 1.0, -0.8],
    primaryRoute: '/issues',
    secondaryRoute: '/issues/new',
    primaryActionLabel: 'Danh sách phiếu xuất',
    secondaryActionLabel: '+ Tạo phiếu xuất',
    accentColor: '#2563EB',
  },
  {
    id: 'ai-vision',
    label: 'Trạm Quét AI Vision',
    shortLabel: 'AI Quét HĐ',
    description:
      'Máy quét hóa đơn Gemini Vision theo quy trình Human-in-the-Loop: trích xuất bản nháp, đối khớp SKU trước khi chốt tồn.',
    position: [-5.4, 0, 5.4],
    cameraPos: [-8.6, 3.8, 10.6],
    lookAt: [-5.4, 1.1, 5.4],
    primaryRoute: '/ai/scan',
    primaryActionLabel: 'Mở AI Quét hóa đơn',
    accentColor: '#14B8A6',
  },
  {
    id: 'ai-alerts',
    label: 'Lõi Cảnh báo AI 30 ngày',
    shortLabel: 'AI Cảnh báo',
    description:
      'Phân tích tốc độ bán 7/30 ngày bằng SQL trước, LLM giải thích lý do sắp hết và đề xuất số lượng nhập bổ sung.',
    position: [0, 0, -5.8],
    cameraPos: [0, 4.6, -0.6],
    lookAt: [0, 1.8, -5.8],
    primaryRoute: '/ai/alerts',
    primaryActionLabel: 'Mở Cảnh báo AI',
    accentColor: '#F59E0B',
  },
  {
    id: 'ledger',
    label: 'Trạm Sổ cái & Kiểm kê',
    shortLabel: 'Sổ cái',
    description:
      'Sổ cái biến động bất biến (append-only ledger) lưu vết mọi giao dịch nhập, xuất, hoàn phiếu và điều chỉnh kiểm kê.',
    position: [5.4, 0, 5.4],
    cameraPos: [8.6, 3.8, 10.6],
    lookAt: [5.4, 1.1, 5.4],
    primaryRoute: '/movements',
    primaryActionLabel: 'Mở Sổ cái tồn kho',
    accentColor: '#6366F1',
  },
];

export const ZONE_ACCENT_PALETTE = [
  '#0D9488',
  '#0284C7',
  '#D97706',
  '#6366F1',
  '#DB2777',
  '#059669',
];

export const TWIN_STATUS_COLORS: Record<TwinZoneStatus, string> = {
  HEALTHY: '#10B981',
  WARNING: '#F59E0B',
  CRITICAL: '#EF4444',
};

export const TWIN_STATUS_LABELS: Record<TwinZoneStatus, string> = {
  HEALTHY: 'Ổn định',
  WARNING: 'Cần bổ sung',
  CRITICAL: 'Có hàng hết',
};

export const MAX_CRATES_PER_RACK = 12;

export interface TwinProductSnapshot {
  id: number;
  sku: string;
  name: string;
  category: string;
  unit: string;
  stockAtDate: number;
  minStockThreshold: number;
  sold7d: number;
  dayInQty: number;
  dayOutQty: number;
}

export interface TwinZoneSnapshot {
  category: string;
  rackIndex: number;
  skuCount: number;
  totalUnits: number;
  lowStockCount: number;
  outOfStockCount: number;
  fillRatio: number;
  crateCount: number;
  sold7d: number;
  heatScore: number;
  status: TwinZoneStatus;
  accentColor: string;
  products: TwinProductSnapshot[];
}

export interface WarehouseReplaySnapshot {
  date: string;
  dayIndex: number;
  totalDays: number;
  totalUnits: number;
  lowStockCount: number;
  outOfStockCount: number;
  dayInQty: number;
  dayOutQty: number;
  zones: TwinZoneSnapshot[];
  products: TwinProductSnapshot[];
}

export function getRackPosition(rackIndex: number, totalRacks: number): [number, number, number] {
  const safeCount = Math.max(1, totalRacks);
  if (safeCount <= 3) {
    return [(rackIndex - (safeCount - 1) / 2) * 2.8, 0, 0];
  }
  const backCount = Math.ceil(safeCount / 2);
  const frontCount = safeCount - backCount;
  if (rackIndex < backCount) {
    return [(rackIndex - (backCount - 1) / 2) * 2.75, 0, -1.55];
  }
  const frontIdx = rackIndex - backCount;
  return [(frontIdx - (frontCount - 1) / 2) * 2.75, 0, 1.55];
}

export function getRackCameraTarget(rackIndex: number, totalRacks: number): CameraTarget {
  const [x, , z] = getRackPosition(rackIndex, totalRacks);
  return {
    pos: [x + 1.8, 4.1, z + 5.2],
    lookAt: [x, 1.25, z],
  };
}

function addDaysIso(isoDate: string, deltaDays: number): string {
  const [y, m, d] = isoDate.split('-').map(Number);
  const dt = new Date(Date.UTC(y, (m || 1) - 1, (d || 1) + deltaDays));
  const yy = dt.getUTCFullYear();
  const mm = String(dt.getUTCMonth() + 1).padStart(2, '0');
  const dd = String(dt.getUTCDate()).padStart(2, '0');
  return `${yy}-${mm}-${dd}`;
}

export function computeReplaySnapshot(
  replay: WarehouseReplayResponse,
  dateIndex: number
): WarehouseReplaySnapshot {
  const totalDays = replay.timelineDates.length;
  if (totalDays === 0) {
    return {
      date: replay.endDate,
      dayIndex: 0,
      totalDays: 0,
      totalUnits: 0,
      lowStockCount: 0,
      outOfStockCount: 0,
      dayInQty: 0,
      dayOutQty: 0,
      zones: [],
      products: [],
    };
  }

  const clampedIndex = Math.max(0, Math.min(totalDays - 1, Math.round(dateIndex)));
  const selectedDate = replay.timelineDates[clampedIndex];
  const windowStart7d = addDaysIso(selectedDate, -6);

  const futureNetByProduct = new Map<number, number>();
  const sold7dByProduct = new Map<number, number>();
  const dayInByProduct = new Map<number, number>();
  const dayOutByProduct = new Map<number, number>();

  let dayInQty = 0;
  let dayOutQty = 0;

  for (const delta of replay.dailyDeltas) {
    if (delta.date > selectedDate) {
      futureNetByProduct.set(
        delta.productId,
        (futureNetByProduct.get(delta.productId) ?? 0) + delta.netChange
      );
    }
    if (delta.date >= windowStart7d && delta.date <= selectedDate) {
      sold7dByProduct.set(
        delta.productId,
        (sold7dByProduct.get(delta.productId) ?? 0) + delta.outQty
      );
    }
    if (delta.date === selectedDate) {
      dayInByProduct.set(delta.productId, (dayInByProduct.get(delta.productId) ?? 0) + delta.inQty);
      dayOutByProduct.set(
        delta.productId,
        (dayOutByProduct.get(delta.productId) ?? 0) + delta.outQty
      );
      dayInQty += delta.inQty;
      dayOutQty += delta.outQty;
    }
  }

  const products: TwinProductSnapshot[] = replay.products.map((item) => {
    const rawCat = item.category?.trim();
    const category = rawCat && rawCat.length > 0 ? rawCat : 'Khác';
    const futureNet = futureNetByProduct.get(item.id) ?? 0;
    const stockAtDate = Math.max(0, item.currentStock - futureNet);
    return {
      id: item.id,
      sku: item.sku,
      name: item.name,
      category,
      unit: item.unit,
      stockAtDate,
      minStockThreshold: item.minStockThreshold,
      sold7d: sold7dByProduct.get(item.id) ?? 0,
      dayInQty: dayInByProduct.get(item.id) ?? 0,
      dayOutQty: dayOutByProduct.get(item.id) ?? 0,
    };
  });

  const grouped = new Map<string, TwinProductSnapshot[]>();
  for (const p of products) {
    const list = grouped.get(p.category);
    if (list) {
      list.push(p);
    } else {
      grouped.set(p.category, [p]);
    }
  }

  const sortedCategories = Array.from(grouped.entries()).sort(([a], [b]) =>
    a.localeCompare(b, 'vi')
  );

  let totalUnits = 0;
  let lowStockCount = 0;
  let outOfStockCount = 0;

  for (const p of products) {
    totalUnits += p.stockAtDate;
    if (p.stockAtDate === 0) {
      outOfStockCount += 1;
    } else if (p.stockAtDate <= p.minStockThreshold) {
      lowStockCount += 1;
    }
  }

  const preliminaryZones = sortedCategories.slice(0, 6).map(([category, items], rackIndex) => {
    let zoneUnits = 0;
    let zoneLow = 0;
    let zoneOut = 0;
    let zoneSold7d = 0;
    let targetCapacity = 0;

    for (const item of items) {
      zoneUnits += item.stockAtDate;
      zoneSold7d += item.sold7d;
      targetCapacity += Math.max(item.minStockThreshold * 3, 24);
      if (item.stockAtDate === 0) {
        zoneOut += 1;
      } else if (item.stockAtDate <= item.minStockThreshold) {
        zoneLow += 1;
      }
    }

    const rawRatio = targetCapacity > 0 ? zoneUnits / targetCapacity : 0;
    const fillRatio = zoneUnits === 0 ? 0 : Math.max(0.08, Math.min(1, Number(rawRatio.toFixed(2))));
    const crateCount =
      zoneUnits === 0
        ? 0
        : Math.max(1, Math.min(MAX_CRATES_PER_RACK, Math.round(fillRatio * MAX_CRATES_PER_RACK)));

    const status: TwinZoneStatus =
      zoneOut > 0 ? 'CRITICAL' : zoneLow > 0 ? 'WARNING' : 'HEALTHY';

    const sortedItems = [...items].sort((a, b) => {
      const aTier = a.stockAtDate === 0 ? 0 : a.stockAtDate <= a.minStockThreshold ? 1 : 2;
      const bTier = b.stockAtDate === 0 ? 0 : b.stockAtDate <= b.minStockThreshold ? 1 : 2;
      if (aTier !== bTier) {
        return aTier - bTier;
      }
      if (a.stockAtDate !== b.stockAtDate) {
        return a.stockAtDate - b.stockAtDate;
      }
      return a.sku.localeCompare(b.sku);
    });

    return {
      category,
      rackIndex,
      skuCount: items.length,
      totalUnits: zoneUnits,
      lowStockCount: zoneLow,
      outOfStockCount: zoneOut,
      fillRatio,
      crateCount,
      sold7d: zoneSold7d,
      status,
      accentColor: ZONE_ACCENT_PALETTE[rackIndex % ZONE_ACCENT_PALETTE.length],
      products: sortedItems,
    };
  });

  const maxZoneSold7d = preliminaryZones.reduce((max, z) => Math.max(max, z.sold7d), 0);

  const zones: TwinZoneSnapshot[] = preliminaryZones.map((zone) => ({
    ...zone,
    heatScore: maxZoneSold7d > 0 ? Number((zone.sold7d / maxZoneSold7d).toFixed(3)) : 0,
  }));

  return {
    date: selectedDate,
    dayIndex: clampedIndex,
    totalDays,
    totalUnits,
    lowStockCount,
    outOfStockCount,
    dayInQty,
    dayOutQty,
    zones,
    products,
  };
}

export function normalizeVietnameseText(input: string): string {
  return input
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/đ/g, 'd')
    .replace(/Đ/g, 'd')
    .toLowerCase()
    .trim();
}

export function searchWarehouseProducts(
  products: TwinProductSnapshot[],
  query: string,
  limit = 8
): TwinProductSnapshot[] {
  const normalizedQuery = normalizeVietnameseText(query);
  if (!normalizedQuery) {
    return products.slice(0, limit);
  }

  const scored: Array<{ product: TwinProductSnapshot; score: number }> = [];
  for (const product of products) {
    const skuNorm = normalizeVietnameseText(product.sku);
    const nameNorm = normalizeVietnameseText(product.name);
    const catNorm = normalizeVietnameseText(product.category);

    let score = 0;
    if (skuNorm === normalizedQuery) {
      score = 100;
    } else if (skuNorm.startsWith(normalizedQuery)) {
      score = 80;
    } else if (skuNorm.includes(normalizedQuery)) {
      score = 60;
    } else if (nameNorm.startsWith(normalizedQuery)) {
      score = 50;
    } else if (nameNorm.includes(normalizedQuery)) {
      score = 40;
    } else if (catNorm.includes(normalizedQuery)) {
      score = 20;
    }

    if (score > 0) {
      scored.push({ product, score });
    }
  }

  return scored
    .sort((a, b) => (b.score !== a.score ? b.score - a.score : a.product.sku.localeCompare(b.product.sku)))
    .slice(0, limit)
    .map((entry) => entry.product);
}

export function computeHeatColor(heatScore: number): string {
  if (heatScore >= 0.75) {
    return '#EF4444';
  }
  if (heatScore >= 0.5) {
    return '#F59E0B';
  }
  if (heatScore >= 0.25) {
    return '#14B8A6';
  }
  return '#38BDF8';
}

export function detectWebGLSupport(): boolean {
  if (typeof document === 'undefined') {
    return false;
  }
  try {
    const canvas = document.createElement('canvas');
    const context =
      canvas.getContext('webgl2') ??
      canvas.getContext('webgl') ??
      canvas.getContext('experimental-webgl');
    return Boolean(context);
  } catch {
    return false;
  }
}
