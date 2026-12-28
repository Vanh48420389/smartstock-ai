import type {
  AiScanStatus,
  MatchedProduct,
  MatchStatus,
  ProductCandidate,
  ReceiptScanPreviewResponse,
} from '@/features/ai-scan/aiScanApi';
import { isApiError } from '@/shared/types/api';
import { computeDocumentTotal, computeLineTotal } from '@/shared/utils/inventoryMath';

export const MAX_INVOICE_FILE_SIZE_BYTES = 10 * 1024 * 1024;
export const ALLOWED_INVOICE_MIME_TYPES = ['image/jpeg', 'image/png', 'image/webp'] as const;
export const LOW_CONFIDENCE_THRESHOLD = 0.75;
export const GRAND_TOTAL_MISMATCH_RATIO = 0.01;

export interface InvoiceFileValidationResult {
  valid: boolean;
  error?: string;
}

export interface TagMeta {
  label: string;
  color: string;
}

export interface WarningTagMeta extends TagMeta {
  description: string;
}

export interface EditableScanRow {
  rowKey: string;
  rawSku: string | null;
  rawName: string | null;
  rawUnit: string | null;
  productId: number | null;
  quantity: number | null;
  unitPrice: number | null;
  extractedLineTotal: number | null;
  confidence: number | null;
  warnings: string[];
  matchStatus: MatchStatus;
  note: string;
  matchedProduct: MatchedProduct | null;
  candidates: ProductCandidate[];
}

export function validateInvoiceFile(file: {
  type: string;
  size: number;
  name?: string;
}): InvoiceFileValidationResult {
  const mimeType = file.type.trim().toLowerCase();
  const isAllowedMime = (ALLOWED_INVOICE_MIME_TYPES as readonly string[]).includes(mimeType);
  if (!isAllowedMime) {
    return {
      valid: false,
      error: 'Chỉ chấp nhận ảnh hóa đơn định dạng JPEG (.jpg/.jpeg), PNG (.png) hoặc WEBP (.webp).',
    };
  }

  if (file.size <= 0) {
    return {
      valid: false,
      error: 'Tệp ảnh rỗng. Vui lòng chọn ảnh hóa đơn hợp lệ.',
    };
  }

  if (file.size > MAX_INVOICE_FILE_SIZE_BYTES) {
    return {
      valid: false,
      error: 'Dung lượng ảnh vượt quá giới hạn 10MB. Vui lòng nén hoặc chọn ảnh nhỏ hơn.',
    };
  }

  return { valid: true };
}

const SCAN_STATUS_META: Record<AiScanStatus, TagMeta> = {
  PROCESSING: { label: 'Đang xử lý', color: 'processing' },
  EXTRACTED: { label: 'Chờ kiểm duyệt', color: 'gold' },
  CONFIRMED: { label: 'Đã xác nhận', color: 'success' },
  REJECTED: { label: 'Đã hủy nháp', color: 'default' },
  FAILED: { label: 'Thất bại', color: 'error' },
};

export function getScanStatusMeta(status: AiScanStatus): TagMeta {
  return SCAN_STATUS_META[status];
}

const MATCH_STATUS_META: Record<MatchStatus, TagMeta> = {
  EXACT_MATCH: { label: 'Khớp chính xác', color: 'success' },
  SUGGESTED_MATCH: { label: 'Gợi ý khớp', color: 'blue' },
  UNMATCHED: { label: 'Chưa khớp', color: 'error' },
};

export function getMatchStatusMeta(status: MatchStatus): TagMeta {
  return MATCH_STATUS_META[status];
}

const WARNING_TAG_META: Record<string, WarningTagMeta> = {
  PRODUCT_UNMATCHED: {
    label: 'Chưa khớp SP',
    color: 'red',
    description: 'Chưa tìm thấy sản phẩm tương ứng trong danh mục. Hãy chọn sản phẩm hoặc tạo nhanh SP.',
  },
  LINE_TOTAL_MISMATCH: {
    label: 'Lệch thành tiền',
    color: 'red',
    description: 'Số lượng × Đơn giá chênh lệch > 1% so với thành tiền AI đọc trên hóa đơn.',
  },
  GRAND_TOTAL_MISMATCH: {
    label: 'Lệch tổng hóa đơn',
    color: 'volcano',
    description: 'Tổng thành tiền các dòng chênh lệch > 1% so với tổng tiền AI đọc trên hóa đơn.',
  },
  LOW_CONFIDENCE: {
    label: 'Độ tin cậy thấp',
    color: 'orange',
    description: 'AI không chắc chắn (< 75%) về dữ liệu dòng này. Vui lòng đối chiếu kỹ với ảnh gốc.',
  },
};

export function getWarningTagMeta(warning: string): WarningTagMeta {
  const matched = WARNING_TAG_META[warning];
  if (matched) {
    return matched;
  }
  return {
    label: warning,
    color: 'default',
    description: 'Cảnh báo kiểm duyệt từ hệ thống AI.',
  };
}

export function getConfidenceBadgeColor(confidence: number | null | undefined): string {
  if (confidence === null || confidence === undefined || !Number.isFinite(confidence)) {
    return 'default';
  }
  if (confidence >= 0.9) {
    return 'success';
  }
  if (confidence >= LOW_CONFIDENCE_THRESHOLD) {
    return 'gold';
  }
  return 'error';
}

export function formatConfidencePercent(confidence: number | null | undefined): string {
  if (confidence === null || confidence === undefined || !Number.isFinite(confidence)) {
    return '—';
  }
  const pct = Math.round(Math.max(0, Math.min(1, confidence)) * 100);
  return `${pct}%`;
}

export function formatLatency(latencyMs: number | null | undefined): string {
  if (latencyMs === null || latencyMs === undefined || !Number.isFinite(latencyMs) || latencyMs < 0) {
    return '—';
  }
  if (latencyMs >= 1000) {
    return `${(latencyMs / 1000).toLocaleString('vi-VN', {
      minimumFractionDigits: 1,
      maximumFractionDigits: 1,
    })}s`;
  }
  return `${Math.round(latencyMs)}ms`;
}

export function computeScanLineTotal(
  quantity: number | null | undefined,
  unitPrice: number | null | undefined
): number {
  return computeLineTotal(quantity, unitPrice);
}

export function computeScanGrandTotal(
  rows: ReadonlyArray<{ quantity: number | null | undefined; unitPrice: number | null | undefined }>
): number {
  return computeDocumentTotal(rows);
}

export function isGrandTotalMismatch(
  computedGrandTotal: number,
  extractedGrandTotal: number | null | undefined
): boolean {
  if (
    extractedGrandTotal === null ||
    extractedGrandTotal === undefined ||
    !Number.isFinite(extractedGrandTotal) ||
    !Number.isFinite(computedGrandTotal)
  ) {
    return false;
  }
  const delta = Math.abs(computedGrandTotal - extractedGrandTotal);
  const reference = Math.max(computedGrandTotal, extractedGrandTotal);
  return delta > reference * GRAND_TOTAL_MISMATCH_RATIO;
}

export function rowHasCriticalWarning(
  row: Pick<EditableScanRow, 'productId' | 'warnings'>
): boolean {
  if (!row.productId) {
    return true;
  }
  return row.warnings.includes('PRODUCT_UNMATCHED') || row.warnings.includes('LINE_TOTAL_MISMATCH');
}

export function rowHasWarning(
  row: Pick<EditableScanRow, 'productId' | 'confidence' | 'warnings'>
): boolean {
  if (!row.productId || row.warnings.length > 0) {
    return true;
  }
  return (
    row.confidence !== null &&
    Number.isFinite(row.confidence) &&
    row.confidence < LOW_CONFIDENCE_THRESHOLD
  );
}

export interface AiScanRowValidationInput {
  productId: number | null | undefined;
  quantity: number | null | undefined;
  unitPrice?: number | null | undefined;
}

export function isAiScanRowValid(row: AiScanRowValidationInput): boolean {
  const validProduct =
    typeof row.productId === 'number' && Number.isInteger(row.productId) && row.productId > 0;
  const validQty =
    typeof row.quantity === 'number' && Number.isInteger(row.quantity) && row.quantity > 0;
  const validPrice =
    row.unitPrice === undefined ||
    (typeof row.unitPrice === 'number' && Number.isFinite(row.unitPrice) && row.unitPrice >= 0);
  return validProduct && validQty && validPrice;
}

export function countInvalidAiScanRows(rows: ReadonlyArray<AiScanRowValidationInput>): number {
  return rows.filter((row) => !isAiScanRowValid(row)).length;
}

export function canConfirmAiScan(
  supplierId: number | null | undefined,
  rows: ReadonlyArray<AiScanRowValidationInput>
): boolean {
  if (typeof supplierId !== 'number' || !Number.isInteger(supplierId) || supplierId <= 0) {
    return false;
  }
  if (rows.length === 0) {
    return false;
  }
  return rows.every(isAiScanRowValid);
}

export function buildEditableRowsFromPreview(
  preview: ReceiptScanPreviewResponse
): EditableScanRow[] {
  return preview.items.map((item, idx) => ({
    rowKey: `scan-${preview.scanLogId}-line-${item.lineIndex ?? idx}`,
    rawSku: item.rawSku,
    rawName: item.rawName,
    rawUnit: item.rawUnit,
    productId: item.matchedProduct?.id ?? null,
    quantity: item.quantity > 0 ? item.quantity : 1,
    unitPrice: typeof item.unitPrice === 'number' && item.unitPrice >= 0 ? item.unitPrice : 0,
    extractedLineTotal: item.extractedLineTotal,
    confidence: item.confidence,
    warnings: Array.isArray(item.warnings) ? [...item.warnings] : [],
    matchStatus: item.matchStatus,
    note: item.note ?? '',
    matchedProduct: item.matchedProduct,
    candidates: Array.isArray(item.candidates) ? [...item.candidates] : [],
  }));
}

export function classifyScanError(error: unknown): {
  code: string | null;
  title: string;
  alertType: 'error' | 'warning';
} {
  if (isApiError(error)) {
    if (error.code === 'AI_INVALID_DOCUMENT' || error.status === 422) {
      return {
        code: error.code,
        title: 'Ảnh tải lên không phải hóa đơn hợp lệ',
        alertType: 'warning',
      };
    }
    if (error.code === 'INVALID_FILE_FORMAT') {
      return {
        code: error.code,
        title: 'Định dạng tệp ảnh không hợp lệ',
        alertType: 'error',
      };
    }
    if (error.code === 'AI_RATE_LIMITED' || error.status === 429) {
      return {
        code: error.code,
        title: 'Vượt quá giới hạn yêu cầu AI',
        alertType: 'warning',
      };
    }
    return {
      code: error.code,
      title: 'Không thể trích xuất hóa đơn bằng AI',
      alertType: 'error',
    };
  }
  return {
    code: null,
    title: 'Không thể trích xuất hóa đơn bằng AI',
    alertType: 'error',
  };
}
