import { describe, expect, it } from 'vitest';
import {
  computeDocumentTotal,
  computeLineTotal,
  matchesVietnameseSearch,
  roundCurrency,
} from '@/shared/utils/inventoryMath';

describe('inventoryMath helpers', () => {
  it('rounds floating-point multiplication cleanly to 2 decimal places', () => {
    expect(roundCurrency(10350.000000000002)).toBe(10350);
    expect(computeLineTotal(3, 3450.1)).toBe(10350.3);
    expect(computeLineTotal(120, 3450)).toBe(414000);
    expect(computeLineTotal(48, 7200)).toBe(345600);
  });

  it('returns 0 for missing, zero, or invalid line inputs', () => {
    expect(computeLineTotal(null, 5000)).toBe(0);
    expect(computeLineTotal(10, undefined)).toBe(0);
    expect(computeLineTotal(0, 5000)).toBe(0);
    expect(computeLineTotal(-2, 5000)).toBe(0);
    expect(computeLineTotal(5, -100)).toBe(0);
  });

  it('computes grand document total across multiple lines', () => {
    const total = computeDocumentTotal([
      { quantity: 120, unitPrice: 3450 },
      { quantity: 48, unitPrice: 7200 },
      { quantity: null, unitPrice: 1000 },
    ]);
    expect(total).toBe(759600);
    expect(computeDocumentTotal([])).toBe(0);
  });

  it('matches Vietnamese queries regardless of diacritics or đ/Đ', () => {
    expect(matchesVietnameseSearch('nuoc suoi', 'AQUA-500ML — Nước suối Aquafina 500ml')).toBe(
      true
    );
    expect(matchesVietnameseSearch('duong trang', 'Đường trắng tinh luyện 1kg')).toBe(true);
    expect(matchesVietnameseSearch('coca', 'Nước suối Aquafina')).toBe(false);
    expect(matchesVietnameseSearch('   ', 'Bất kỳ sản phẩm nào')).toBe(true);
  });
});
