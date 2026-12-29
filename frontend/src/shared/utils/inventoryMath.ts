export interface LineCalculationInput {
  quantity?: number | null;
  unitPrice?: number | null;
}

/**
 * Rounds currency values to 2 decimal places using HALF_UP-style adjustment
 * to avoid IEEE-754 floating-point display artifacts (e.g., 10350.000000000002).
 */
export function roundCurrency(value: number): number {
  if (!Number.isFinite(value)) {
    return 0;
  }
  const sign = value < 0 ? -1 : 1;
  const absScaled = Math.round((Math.abs(value) + Number.EPSILON) * 100);
  return (sign * absScaled) / 100;
}

/**
 * Computes line total = quantity * unitPrice rounded to 2 decimal places.
 * Returns 0 when either quantity or unitPrice is missing/invalid/non-positive.
 */
export function computeLineTotal(
  quantity: number | null | undefined,
  unitPrice: number | null | undefined
): number {
  if (
    quantity === null ||
    quantity === undefined ||
    unitPrice === null ||
    unitPrice === undefined ||
    !Number.isFinite(quantity) ||
    !Number.isFinite(unitPrice) ||
    quantity <= 0 ||
    unitPrice < 0
  ) {
    return 0;
  }
  return roundCurrency(quantity * unitPrice);
}

/**
 * Sums all line totals for a receipt or issue document.
 */
export function computeDocumentTotal(items: ReadonlyArray<LineCalculationInput>): number {
  let total = 0;
  for (const item of items) {
    total += computeLineTotal(item.quantity, item.unitPrice);
  }
  return roundCurrency(total);
}

/**
 * Normalizes Vietnamese text by stripping combining diacritics and mapping đ -> d
 * for responsive local Select / AutoComplete filtering.
 */
export function normalizeVietnameseText(raw: string | null | undefined): string {
  if (!raw) {
    return '';
  }
  return raw
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/đ/g, 'd')
    .replace(/Đ/g, 'D')
    .toLowerCase()
    .trim();
}

export function matchesVietnameseSearch(
  query: string,
  ...targets: Array<string | null | undefined>
): boolean {
  const normalizedQuery = normalizeVietnameseText(query);
  if (!normalizedQuery) {
    return true;
  }
  return targets.some((target) => normalizeVietnameseText(target).includes(normalizedQuery));
}
